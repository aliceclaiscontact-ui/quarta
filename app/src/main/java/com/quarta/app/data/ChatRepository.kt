package com.quarta.app.data

import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.DatabaseReference
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import com.google.firebase.database.MutableData
import com.google.firebase.database.Transaction
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancel
import kotlinx.coroutines.tasks.await
import kotlin.coroutines.resume
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import javax.crypto.SecretKey

data class ChatItem(
    val id: String,
    val type: String,
    val title: String,
    val description: String,
    val participants: List<String>,
    val ownerUid: String,
    val admins: List<String>,
    val updatedAt: Long,
    val isVerified: Boolean = false,
    val nickname: String = "",
    val nicknameLower: String = "",
    val keyIssuerUid: String = "",
    val encryptedKeys: Map<String, EncryptedKeyPackage> = emptyMap(),
    val keyVersion: Int = 1,
    val keyVersions: Map<Int, GroupKeyVersion> = emptyMap(),
    val memberUids: Set<String> = emptySet()
) {
    fun peerUid(myUid: String): String? =
        if (type == "direct") participants.firstOrNull { it != myUid } else null
}

data class EncryptedKeyPackage(val ciphertext: String, val iv: String)

data class GroupKeyVersion(
    val issuerUid: String,
    val members: Map<String, EncryptedKeyPackage>
)

data class ChatMessage(
    val id: String,
    val senderUid: String,
    val ciphertext: String = "",
    val iv: String = "",
    val publicText: String = "",
    val keyVersion: Int = 1,
    val createdAt: Long,
    val editedAt: Long? = null,
    val readBy: List<String> = emptyList(),
    val replyTo: String? = null,
    val reactions: Map<String, String> = emptyMap(),
    val attachment: ChatAttachment? = null
)

data class ChatAttachment(
    val type: String,
    val url: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val durationMs: Long = 0L,
    val width: Int = 0,
    val height: Int = 0
)

data class DecryptedMessage(val message: ChatMessage, val text: String)

data class UserSearchResult(
    val uid: String,
    val nickname: String,
    val firstName: String,
    val lastName: String,
    val bio: String,
    val profileColor: String,
    val verified: Boolean
) {
    val displayName: String
        get() = listOf(firstName, lastName).filter { it.isNotBlank() }.joinToString(" ").ifBlank { nickname }
}

class RealtimeListener internal constructor(
    private val reference: DatabaseReference,
    private val listener: ValueEventListener,
    private val onRemove: () -> Unit = {}
) {
    fun remove() {
        reference.removeEventListener(listener)
        onRemove()
    }
}

/**
 * Realtime Database adapter for the schema already used by quarta (5).html.
 * Direct/group/favorites messages are end-to-end encrypted. Public channel posts are public by design.
 */
class ChatRepository(
    private val database: FirebaseDatabase,
    private val accounts: AccountRepository
) {
    private val chatKeys = mutableMapOf<String, SecretKey>()

    private fun memberMap(uids: Collection<String>): Map<String, Boolean> =
        uids.distinct().associateWith { true }

    private suspend fun syncChatMemberIndexes(
        chatId: String,
        previous: Collection<String>,
        current: Collection<String>
    ) {
        val oldMembers = previous.toSet()
        val newMembers = current.toSet()
        val updates = mutableMapOf<String, Any?>()
        (oldMembers - newMembers).forEach { uid ->
            updates["chatMembers/$uid/$chatId"] = null
        }
        (newMembers - oldMembers).forEach { uid ->
            updates["chatMembers/$uid/$chatId"] = true
        }
        if (updates.isNotEmpty()) database.getReference().updateChildren(updates).await()
    }

    private suspend fun publishChannelIndex(chat: ChatItem) {
        require(chat.type == "channel")
        database.getReference("publicChannels/${chat.id}").updateChildren(
            mapOf(
                "id" to chat.id,
                "type" to "channel",
                "title" to chat.title,
                "description" to chat.description,
                "nickname" to chat.nickname,
                "nicknameLower" to chat.nicknameLower,
                "ownerUid" to chat.ownerUid,
                "verified" to chat.isVerified,
                "updatedAt" to chat.updatedAt
            )
        ).await()
    }

    suspend fun ensureFavorites(profile: QuartaProfile) {
        val chatId = "favorites_${profile.uid}"
        val reference = database.getReference("chats/$chatId")
        val snapshot = reference.get().await()
        if (!snapshot.exists()) {
            val now = System.currentTimeMillis()
            reference.setValue(
                mapOf(
                    "id" to chatId,
                    "type" to "favorites",
                    "title" to "Избранное",
                    "description" to "Личные заметки и сохранённые сообщения",
                    "ownerUid" to profile.uid,
                    "admins" to listOf(profile.uid),
                    "participants" to listOf(profile.uid),
                    "members" to mapOf(profile.uid to true),
                    "createdAt" to now,
                    "updatedAt" to now
                )
            ).await()
        } else if (!snapshot.child("members/${profile.uid}").exists()) {
            reference.child("members/${profile.uid}").setValue(true).await()
        }
        database.getReference("chatMembers/${profile.uid}/$chatId").setValue(true).await()
    }

    fun observeChat(
        chatId: String,
        onChanged: (ChatItem) -> Unit,
        onError: (Throwable) -> Unit
    ): RealtimeListener {
        val reference = database.getReference("chats/$chatId")
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val chat = parseChat(snapshot)
                if (chat != null) onChanged(chat)
            }
            override fun onCancelled(error: DatabaseError) = onError(error.toException())
        }
        reference.addValueEventListener(listener)
        return RealtimeListener(reference, listener)
    }

    fun observeChats(
        uid: String,
        onChanged: (List<ChatItem>) -> Unit,
        onError: (Throwable) -> Unit
    ): RealtimeListener {
        val reference = database.getReference("chatMembers/$uid")
        val ioScope = kotlinx.coroutines.CoroutineScope(
            kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO
        )
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                ioScope.launch {
                    val chats = snapshot.children.mapNotNull { indexEntry ->
                        if (indexEntry.getValue(Boolean::class.java) != true) return@mapNotNull null
                        val chatSnapshot = runCatching {
                            database.getReference("chats/${indexEntry.key}").get().await()
                        }.getOrNull() ?: return@mapNotNull null
                        val chat = parseChat(chatSnapshot) ?: return@mapNotNull null
                        val deletedForMe = chatSnapshot.child("deletedFor").child(uid).getValue(Boolean::class.java) == true
                        if (!deletedForMe) chat else null
                    }.sortedWith(
                        compareByDescending<ChatItem> { it.type == "favorites" }
                            .thenByDescending { it.updatedAt }
                    )
                    onChanged(chats)
                }
            }
            override fun onCancelled(error: DatabaseError) = onError(error.toException())
        }
        reference.addValueEventListener(listener)
        return RealtimeListener(reference, listener) { ioScope.cancel() }
    }

    fun observeMessages(
        chatId: String,
        onChanged: (List<ChatMessage>) -> Unit,
        onError: (Throwable) -> Unit
    ): RealtimeListener {
        val reference = database.getReference("messages/$chatId")
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val messages = snapshot.children.mapNotNull(::parseMessage).sortedBy { it.createdAt }
                onChanged(messages)
            }
            override fun onCancelled(error: DatabaseError) = onError(error.toException())
        }
        reference.addValueEventListener(listener)
        return RealtimeListener(reference, listener)
    }

    fun observeTyping(
        chatId: String,
        currentUid: String,
        onChanged: (Boolean) -> Unit,
        onError: (Throwable) -> Unit
    ): RealtimeListener {
        val reference = database.getReference("typing/$chatId")
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val now = System.currentTimeMillis()
                val someoneTyping = snapshot.children.any { child ->
                    val uid = child.key
                    val timestamp = child.getValue(Long::class.java) ?: 0L
                    uid != null && uid != currentUid && now - timestamp < 6_000L
                }
                onChanged(someoneTyping)
            }
            override fun onCancelled(error: DatabaseError) = onError(error.toException())
        }
        reference.addValueEventListener(listener)
        return RealtimeListener(reference, listener)
    }

    suspend fun setTyping(profile: QuartaProfile, chat: ChatItem, typing: Boolean) {
        val reference = database.getReference("typing/${chat.id}/${profile.uid}")
        if (typing) reference.setValue(System.currentTimeMillis()).await()
        else reference.removeValue().await()
    }

    suspend fun resolveTitle(profile: QuartaProfile, chat: ChatItem): String {
        if (chat.type == "favorites") return "Избранное"
        if (chat.title.isNotBlank()) return chat.title
        if (chat.type == "direct") {
            val peerUid = chat.peerUid(profile.uid) ?: return "Личная переписка"
            val user = database.getReference("publicProfiles/$peerUid").get().await()
            val name = listOf(
                user.child("firstName").getValue(String::class.java).orEmpty(),
                user.child("lastName").getValue(String::class.java).orEmpty()
            ).filter { it.isNotBlank() }.joinToString(" ")
            return name.ifBlank {
                user.child("nickname").getValue(String::class.java)?.let { "@$it" } ?: "Пользователь"
            }
        }
        return if (chat.type == "channel") "Канал" else "Группа"
    }

    suspend fun loadRoomMembers(chat: ChatItem): List<UserSearchResult> {
        val memberIds = if (chat.type == "channel") {
            database.getReference("channelSubscriptions/${chat.id}").get().await()
                .children.filter { it.getValue(Boolean::class.java) == true }
                .mapNotNull { it.key }
        } else {
            chat.memberUids.ifEmpty { chat.participants.toSet() }.toList()
        }
        return memberIds.mapNotNull { uid ->
            val snapshot = database.getReference("publicProfiles/$uid").get().await()
            if (!snapshot.exists()) return@mapNotNull null
            UserSearchResult(
                uid = uid,
                nickname = snapshot.child("nickname").getValue(String::class.java).orEmpty(),
                firstName = snapshot.child("firstName").getValue(String::class.java).orEmpty(),
                lastName = snapshot.child("lastName").getValue(String::class.java).orEmpty(),
                bio = snapshot.child("bio").getValue(String::class.java).orEmpty(),
                profileColor = snapshot.child("profileColor").getValue(String::class.java) ?: "#487898",
                verified = snapshot.child("verified").getValue(Boolean::class.java) == true ||
                    snapshot.child("subscription").getValue(String::class.java) == "owner"
            )
        }
    }

    suspend fun loadOwnedChannels(profile: QuartaProfile): List<ChatItem> {
        val index = database.getReference("publicChannels").get().await()
        return index.children
            .filter { it.child("ownerUid").getValue(String::class.java) == profile.uid }
            .mapNotNull { entry ->
                runCatching {
                    parseChat(database.getReference("chats/${entry.key}").get().await())
                }.getOrNull()
            }
            .sortedBy { it.title.lowercase() }
    }

    suspend fun loadContacts(profile: QuartaProfile): List<UserSearchResult> {
        val contactSnapshot = database.getReference("users/${profile.uid}/contacts").get().await()
        val contactUids = contactSnapshot.children.mapNotNull { it.getValue(String::class.java) }
        return contactUids.mapNotNull { uid ->
            val user = database.getReference("publicProfiles/$uid").get().await()
            if (!user.exists()) return@mapNotNull null
            UserSearchResult(
                uid = uid,
                nickname = user.child("nickname").getValue(String::class.java).orEmpty(),
                firstName = user.child("firstName").getValue(String::class.java).orEmpty(),
                lastName = user.child("lastName").getValue(String::class.java).orEmpty(),
                bio = user.child("bio").getValue(String::class.java).orEmpty(),
                profileColor = user.child("profileColor").getValue(String::class.java) ?: "#487898",
                verified = user.child("verified").getValue(Boolean::class.java) == true ||
                    user.child("subscription").getValue(String::class.java) == "owner"
            )
        }
    }

    suspend fun addContact(profile: QuartaProfile, targetUid: String) {
        require(targetUid != profile.uid) { "Нельзя добавить самого себя" }
        val target = database.getReference("publicProfiles/$targetUid").get().await()
        check(target.exists()) { "Пользователь не найден" }
        val reference = database.getReference("users/${profile.uid}/contacts")
        val current = reference.get().await().children.mapNotNull { it.getValue(String::class.java) }
        if (targetUid !in current) reference.setValue(current + targetUid).await()
    }

    suspend fun removeContact(profile: QuartaProfile, targetUid: String) {
        val reference = database.getReference("users/${profile.uid}/contacts")
        val current = reference.get().await().children.mapNotNull { it.getValue(String::class.java) }
        if (targetUid in current) reference.setValue(current.filterNot { it == targetUid }).await()
    }

    suspend fun searchUsers(query: String, currentUid: String): List<UserSearchResult> {
        val term = query.trim().removePrefix("@").lowercase()
        if (term.isBlank()) return emptyList()
        val snapshot = database.getReference("publicProfiles").get().await()
        return snapshot.children.mapNotNull { user ->
            val uid = user.key ?: return@mapNotNull null
            if (uid == currentUid) return@mapNotNull null
            val nickname = user.child("nickname").getValue(String::class.java).orEmpty()
            val nicknameLower = user.child("nicknameLower").getValue(String::class.java)
                ?: nickname.lowercase()
            val aliases = user.child("usernames").children.mapNotNull { it.getValue(String::class.java) }
            if (!nicknameLower.contains(term) && aliases.none { it.lowercase().contains(term) }) {
                return@mapNotNull null
            }
            UserSearchResult(
                uid = uid,
                nickname = nickname,
                firstName = user.child("firstName").getValue(String::class.java).orEmpty(),
                lastName = user.child("lastName").getValue(String::class.java).orEmpty(),
                bio = user.child("bio").getValue(String::class.java).orEmpty(),
                profileColor = user.child("profileColor").getValue(String::class.java) ?: "#487898",
                verified = user.child("verified").getValue(Boolean::class.java) == true ||
                    user.child("subscription").getValue(String::class.java) == "owner"
            )
        }.sortedBy { it.nickname.lowercase() }.take(30)
    }

    suspend fun searchChannels(query: String): List<ChatItem> {
        val term = query.trim().removePrefix("@").lowercase()
        if (term.isBlank()) return emptyList()
        val snapshot = database.getReference("publicChannels").get().await()
        val entries = snapshot.children.filter { entry ->
            val handle = entry.child("nicknameLower").getValue(String::class.java).orEmpty()
            val title = entry.child("title").getValue(String::class.java).orEmpty()
            handle.contains(term) || title.contains(term, ignoreCase = true)
        }.take(30)
        return entries.mapNotNull { entry ->
            runCatching {
                parseChat(database.getReference("chats/${entry.key}").get().await())
            }.getOrNull()
        }.sortedWith(compareByDescending<ChatItem> { it.isVerified }.thenBy { it.title.lowercase() })
    }

    suspend fun subscribeToChannel(profile: QuartaProfile, chat: ChatItem): ChatItem {
        require(chat.type == "channel") { "Это не канал" }
        check(chat.ownerUid != profile.uid) { "Вы владелец этого канала" }
        val joinedRoomLimit = if (profile.isOwner || profile.subscription == "super") 100 else 10
        check(countJoinedRooms(profile.uid) < joinedRoomLimit) {
            "Достигнут лимит в $joinedRoomLimit групп и каналов для вашего тарифа"
        }
        database.getReference("chats/${chat.id}/members/${profile.uid}").setValue(true).await()
        database.getReference("channelSubscriptions/${chat.id}/${profile.uid}").setValue(true).await()
        database.getReference("chatMembers/${profile.uid}/${chat.id}").setValue(true).await()
        val updated = parseChat(database.getReference("chats/${chat.id}").get().await())
            ?: error("Не удалось подписаться на канал")
        return updated
    }

    suspend fun unsubscribeFromChannel(profile: QuartaProfile, chat: ChatItem): ChatItem {
        require(chat.type == "channel") { "Это не канал" }
        check(chat.ownerUid != profile.uid) { "Владелец не может отписаться от своего канала" }
        database.getReference("chats/${chat.id}/members/${profile.uid}").removeValue().await()
        database.getReference("channelSubscriptions/${chat.id}/${profile.uid}").removeValue().await()
        database.getReference("chatMembers/${profile.uid}/${chat.id}").removeValue().await()
        val updated = parseChat(database.getReference("chats/${chat.id}").get().await())
            ?: error("Не удалось отписаться от канала")
        return updated
    }

    private suspend fun countJoinedRooms(uid: String): Int {
        val index = database.getReference("chatMembers/$uid").get().await()
        return index.children.count { entry ->
            if (entry.getValue(Boolean::class.java) != true) return@count false
            val type = runCatching {
                database.getReference("chats/${entry.key}/type").get().await().getValue(String::class.java)
            }.getOrNull()
            type == "group" || type == "channel"
        }
    }


    suspend fun openDirectChat(profile: QuartaProfile, targetUid: String): ChatItem {
        require(targetUid != profile.uid) { "Нельзя создать личный чат с самим собой" }
        val otherSnapshot = database.getReference("publicProfiles/$targetUid").get().await()
        check(otherSnapshot.exists()) { "Пользователь больше не найден" }
        check(otherSnapshot.child("publicKeyJwk").exists()) { "У пользователя не настроено E2EE-шифрование" }

        val pair = listOf(profile.uid, targetUid).sorted()
        val chatId = "direct_${pair[0]}_${pair[1]}"
        val reference = database.getReference("chats/$chatId")
        val existing = reference.get().await()
        if (!existing.exists()) {
            val now = System.currentTimeMillis()
            reference.setValue(
                mapOf(
                    "id" to chatId,
                    "type" to "direct",
                    "participants" to pair,
                    "members" to memberMap(pair),
                    "ownerUid" to profile.uid,
                    "admins" to pair,
                    "createdAt" to now,
                    "updatedAt" to now
                )
            ).await()
            syncChatMemberIndexes(chatId, emptyList(), pair)
        } else {
            if (existing.child("deletedFor").child(profile.uid).getValue(Boolean::class.java) == true) {
                reference.child("deletedFor").child(profile.uid).removeValue().await()
            }
            // Self-heal the index for this authenticated participant on legacy chats.
            if (existing.child("participants").children.any { it.getValue(String::class.java) == profile.uid }) {
                reference.child("members/${profile.uid}").setValue(true).await()
                database.getReference("chatMembers/${profile.uid}/$chatId").setValue(true).await()
            }
        }
        return parseChat(reference.get().await()) ?: error("Не удалось открыть переписку")
    }

    suspend fun createGroup(
        profile: QuartaProfile,
        title: String,
        memberUids: List<String>,
        description: String = ""
    ): ChatItem {
        val cleanTitle = title.trim()
        require(cleanTitle.isNotEmpty()) { "Укажите название группы" }
        require(cleanTitle.length <= 60) { "Название слишком длинное" }
        val participants = (memberUids + profile.uid).distinct()
        require(participants.size >= 2) { "Добавьте хотя бы одного участника" }
        require(participants.size <= 100) { "В группе может быть не более 100 участников на этом этапе" }

        val chatId = "group_${UUID.randomUUID().toString().replace("-", "").take(20)}"
        val key = E2eeCrypto.generateChatKeyBase64()
        val wrappedKeys = wrapKeyForParticipants(profile, participants, key)
        val now = System.currentTimeMillis()
        database.getReference("chats/$chatId").setValue(
            mapOf(
                "id" to chatId,
                "type" to "group",
                "title" to cleanTitle,
                "description" to description.trim(),
                "participants" to participants,
                "members" to memberMap(participants),
                "ownerUid" to profile.uid,
                "admins" to listOf(profile.uid),
                "keyIssuerUid" to profile.uid,
                "encryptedKeys" to wrappedKeys,
                "keyVersion" to 1,
                "createdAt" to now,
                "updatedAt" to now
            )
        ).await()
        syncChatMemberIndexes(chatId, emptyList(), participants)
        return parseChat(database.getReference("chats/$chatId").get().await())
            ?: error("Не удалось создать группу")
    }

    suspend fun createChannel(
        profile: QuartaProfile,
        title: String,
        channelUsername: String,
        description: String = ""
    ): ChatItem {
        val cleanTitle = title.trim()
        require(cleanTitle.isNotEmpty()) { "Укажите название канала" }
        require(cleanTitle.length <= 60) { "Название слишком длинное" }
        val nickname = channelUsername.trim().removePrefix("@")
        require(nickname.matches(Regex("[A-Za-z0-9_]{3,15}"))) {
            "Юзернейм канала: 3–15 символов, латинские буквы, цифры или _"
        }
        val nicknameLower = nickname.lowercase()
        check(!database.getReference("nicknames/$nicknameLower").get().await().exists()) {
            "Этот @username уже занят пользователем"
        }

        val allChannels = database.getReference("publicChannels").get().await()
        val ownedChannels = allChannels.children.count { child ->
            child.child("ownerUid").getValue(String::class.java) == profile.uid
        }
        val maxOwned = if (profile.isOwner || profile.subscription == "super") 100 else 10
        check(ownedChannels < maxOwned) { "Достигнут лимит каналов для вашего тарифа: $maxOwned" }

        val chatId = "channel_${UUID.randomUUID().toString().replace("-", "").take(20)}"
        var handleClaimed = false
        try {
            val now = System.currentTimeMillis()
            database.getReference("chats/$chatId").setValue(
                mapOf(
                    "id" to chatId,
                    "type" to "channel",
                    "title" to cleanTitle,
                    "description" to description.trim(),
                    "nickname" to nickname,
                    "nicknameLower" to nicknameLower,
                    "participants" to listOf(profile.uid),
                    "members" to memberMap(listOf(profile.uid)),
                    "ownerUid" to profile.uid,
                    "admins" to listOf(profile.uid),
                    "createdAt" to now,
                    "updatedAt" to now
                )
            ).await()
            handleClaimed = claimChannelNickname(nicknameLower, nickname, chatId)
            check(handleClaimed) { "Этот @username уже занят каналом" }
            database.getReference("channelSubscriptions/$chatId/${profile.uid}").setValue(true).await()
            syncChatMemberIndexes(chatId, emptyList(), listOf(profile.uid))
            val created = parseChat(database.getReference("chats/$chatId").get().await())
                ?: error("Не удалось создать канал")
            publishChannelIndex(created)
            return created
        } catch (error: Throwable) {
            if (handleClaimed) runCatching { releaseChannelNickname(nicknameLower, chatId) }
            runCatching { database.getReference("publicChannels/$chatId").removeValue().await() }
            runCatching { database.getReference("channelSubscriptions/$chatId").removeValue().await() }
            runCatching { database.getReference("chatMembers/${profile.uid}/$chatId").removeValue().await() }
            runCatching { database.getReference("chats/$chatId").removeValue().await() }
            throw error
        }
    }

    private suspend fun claimChannelNickname(nicknameLower: String, nickname: String, chatId: String): Boolean =
        suspendCancellableCoroutine { continuation ->
            database.getReference("channelNicknames/$nicknameLower").runTransaction(
                object : Transaction.Handler {
                    override fun doTransaction(data: MutableData): Transaction.Result {
                        if (data.value != null) return Transaction.abort()
                        data.value = mapOf("chatId" to chatId, "nickname" to nickname)
                        return Transaction.success(data)
                    }
                    override fun onComplete(error: DatabaseError?, committed: Boolean, snapshot: DataSnapshot?) {
                        if (!continuation.isActive) return
                        if (error != null) continuation.resumeWith(Result.failure(error.toException()))
                        else continuation.resume(committed && snapshot?.child("chatId")?.getValue(String::class.java) == chatId)
                    }
                },
                false
            )
        }

    private suspend fun releaseChannelNickname(nicknameLower: String, chatId: String) =
        suspendCancellableCoroutine<Unit> { continuation ->
            database.getReference("channelNicknames/$nicknameLower").runTransaction(
                object : Transaction.Handler {
                    override fun doTransaction(data: MutableData): Transaction.Result {
                        if (data.child("chatId").getValue(String::class.java) == chatId) data.value = null
                        return Transaction.success(data)
                    }
                    override fun onComplete(error: DatabaseError?, committed: Boolean, snapshot: DataSnapshot?) {
                        if (!continuation.isActive) return
                        if (error != null) continuation.resumeWith(Result.failure(error.toException()))
                        else continuation.resume(Unit)
                    }
                },
                false
            )
        }

    private suspend fun wrapKeyForParticipants(
        issuer: QuartaProfile,
        participants: List<String>,
        rawChatKeyBase64: String
    ): Map<String, Map<String, String>> {
        val issuerPrivateKey = accounts.privateKeyFor(issuer)
        val result = mutableMapOf<String, Map<String, String>>()
        participants.forEach { uid ->
            val memberPublicKey = if (uid == issuer.uid) issuer.publicKeyJwkJson else loadPublicJwk(uid)
            val wrapped = E2eeCrypto.wrapChatKeyForMember(rawChatKeyBase64, issuerPrivateKey, memberPublicKey)
            result[uid] = mapOf("ciphertext" to wrapped.ciphertext, "iv" to wrapped.iv)
        }
        return result
    }

    suspend fun addMembers(
        profile: QuartaProfile,
        chat: ChatItem,
        memberUids: List<String>
    ): ChatItem {
        require(chat.type == "group") { "Добавлять участников можно только в закрытую группу" }
        check(chat.ownerUid == profile.uid) { "Добавлять участников может только владелец группы" }
        val additions = memberUids.distinct().filter { it !in chat.participants && it != profile.uid }
        if (additions.isEmpty()) return chat
        val participants = (chat.participants + additions).distinct()
        require(participants.size <= 100) { "В группе может быть не более 100 участников" }

        val nextVersion = chat.keyVersion + 1
        val nextKey = E2eeCrypto.generateChatKeyBase64()
        val nextPackages = wrapKeyForParticipants(profile, participants, nextKey)
        val updates = mutableMapOf<String, Any?>(
            "participants" to participants,
            "members" to memberMap(participants),
            "encryptedKeys" to nextPackages,
            "keyIssuerUid" to profile.uid,
            "keyVersion" to nextVersion,
            "admins" to chat.admins.filterNot { it == profile.uid },
            "updatedAt" to System.currentTimeMillis()
        )
        updates["members/${profile.uid}"] = null
        updates["keyVersions/${chat.keyVersion}/issuerUid"] = chat.keyIssuerUid.ifBlank { chat.ownerUid }
        updates["keyVersions/${chat.keyVersion}/members"] = chat.encryptedKeys.mapValues { (_, pkg) ->
            mapOf("ciphertext" to pkg.ciphertext, "iv" to pkg.iv)
        }
        updates["keyVersions/$nextVersion/issuerUid"] = profile.uid
        updates["keyVersions/$nextVersion/members"] = nextPackages

        database.getReference("chats/${chat.id}").updateChildren(updates).await()
        syncChatMemberIndexes(chat.id, chat.participants, participants)
        chatKeys.remove("${chat.id}:${chat.keyVersion}")
        return parseChat(database.getReference("chats/${chat.id}").get().await())
            ?: error("Не удалось обновить состав группы")
    }

    suspend fun removeGroupMember(
        profile: QuartaProfile,
        chat: ChatItem,
        memberUid: String
    ): ChatItem {
        require(chat.type == "group") { "Удалять участников можно только из группы" }
        check(chat.ownerUid == profile.uid) { "Удалять участников может только владелец группы" }
        check(memberUid != chat.ownerUid && memberUid != profile.uid) {
            "Нельзя удалить владельца или себя"
        }
        check(memberUid in chat.participants) { "Участник уже отсутствует в группе" }
        val remaining = chat.participants.filterNot { it == memberUid }
        check(remaining.isNotEmpty()) { "В группе должен остаться хотя бы один участник" }

        val nextVersion = chat.keyVersion + 1
        val nextKey = E2eeCrypto.generateChatKeyBase64()
        val nextPackages = wrapKeyForParticipants(profile, remaining, nextKey)
        val updates = mutableMapOf<String, Any>(
            "participants" to remaining,
            "encryptedKeys" to nextPackages,
            "keyIssuerUid" to profile.uid,
            "keyVersion" to nextVersion,
            "updatedAt" to System.currentTimeMillis()
        )
        updates["keyVersions/${chat.keyVersion}/issuerUid"] = chat.keyIssuerUid.ifBlank { chat.ownerUid }
        updates["keyVersions/${chat.keyVersion}/members"] = chat.encryptedKeys.mapValues { (_, pkg) ->
            mapOf("ciphertext" to pkg.ciphertext, "iv" to pkg.iv)
        }
        updates["keyVersions/$nextVersion/issuerUid"] = profile.uid
        updates["keyVersions/$nextVersion/members"] = nextPackages

        database.getReference("chats/${chat.id}").updateChildren(updates).await()
        syncChatMemberIndexes(chat.id, chat.participants, remaining)
        chatKeys.remove("${chat.id}:${chat.keyVersion}")
        return parseChat(database.getReference("chats/${chat.id}").get().await())
            ?: error("Не удалось удалить участника")
    }

    suspend fun leaveGroup(profile: QuartaProfile, chat: ChatItem): ChatItem {
        require(chat.type == "group") { "Это не закрытая группа" }
        check(chat.ownerUid != profile.uid) {
            "Владелец должен сначала передать права другому участнику"
        }
        check(profile.uid in chat.participants) { "Вы уже не состоите в этой группе" }
        val remaining = chat.participants.filterNot { it == profile.uid }
        require(remaining.isNotEmpty()) { "В группе должен остаться хотя бы один участник" }

        val nextVersion = chat.keyVersion + 1
        val nextKey = E2eeCrypto.generateChatKeyBase64()
        val nextPackages = wrapKeyForParticipants(profile, remaining, nextKey)
        val updates = mutableMapOf<String, Any>(
            "participants" to remaining,
            "members" to memberMap(remaining),
            "encryptedKeys" to nextPackages,
            "keyIssuerUid" to profile.uid,
            "keyVersion" to nextVersion,
            "admins" to chat.admins.filterNot { it == profile.uid },
            "updatedAt" to System.currentTimeMillis()
        )
        updates["keyVersions/${chat.keyVersion}/issuerUid"] = chat.keyIssuerUid.ifBlank { chat.ownerUid }
        updates["keyVersions/${chat.keyVersion}/members"] = chat.encryptedKeys.mapValues { (_, pkg) ->
            mapOf("ciphertext" to pkg.ciphertext, "iv" to pkg.iv)
        }
        updates["keyVersions/$nextVersion/issuerUid"] = profile.uid
        updates["keyVersions/$nextVersion/members"] = nextPackages

        database.getReference("chats/${chat.id}").updateChildren(updates).await()
        syncChatMemberIndexes(chat.id, chat.participants, remaining)
        chatKeys.remove("${chat.id}:${chat.keyVersion}")
        return parseChat(database.getReference("chats/${chat.id}").get().await())
            ?: error("Не удалось покинуть группу")
    }

    suspend fun setGroupAdmin(
        profile: QuartaProfile,
        chat: ChatItem,
        targetUid: String,
        makeAdmin: Boolean
    ): ChatItem {
        require(chat.type == "group") { "Роли администраторов доступны только в группах" }
        check(chat.ownerUid == profile.uid) { "Управлять администраторами может только владелец" }
        check(targetUid != chat.ownerUid) { "Владелец уже имеет права администратора" }
        check(targetUid in chat.participants) { "Пользователь не состоит в группе" }
        val admins = chat.admins.toMutableSet()
        if (makeAdmin) admins.add(targetUid) else admins.remove(targetUid)
        database.getReference("chats/${chat.id}").updateChildren(
            mapOf(
                "admins" to admins.toList(),
                "updatedAt" to System.currentTimeMillis()
            )
        ).await()
        return parseChat(database.getReference("chats/${chat.id}").get().await())
            ?: error("Не удалось обновить роли")
    }


    suspend fun sendText(
        profile: QuartaProfile,
        chat: ChatItem,
        plaintext: String,
        replyTo: String? = null
    ): ChatMessage {
        val text = plaintext.trim()
        require(text.isNotEmpty()) { "Сообщение пустое" }
        require(text.length <= 16_000) { "Сообщение слишком длинное" }
        check(chat.participants.contains(profile.uid) || chat.ownerUid == profile.uid) {
            "Вы не состоите в этой беседе"
        }
        val isChannel = chat.type == "channel"
        if (isChannel) {
            check(chat.ownerUid == profile.uid || chat.admins.contains(profile.uid)) {
                "Публиковать в канале могут только администраторы"
            }
        }

        val now = System.currentTimeMillis()
        val messageId = "msg_${now}_${UUID.randomUUID().toString().take(6)}"
        val encrypted = if (isChannel) null else E2eeCrypto.encryptMessage(chatKey(profile, chat), text)
        val message = ChatMessage(
            id = messageId,
            senderUid = profile.uid,
            ciphertext = encrypted?.ciphertext.orEmpty(),
            iv = encrypted?.iv.orEmpty(),
            publicText = if (isChannel) text else "",
            keyVersion = chat.keyVersion,
            createdAt = now,
            readBy = listOf(profile.uid),
            replyTo = replyTo
        )
        val values = mutableMapOf<String, Any?>(
            "id" to message.id,
            "chatId" to chat.id,
            "senderUid" to message.senderUid,
            "authorAsChannel" to isChannel,
            "createdAt" to message.createdAt,
            "keyVersion" to message.keyVersion,
            "editedAt" to null,
            "readBy" to memberMap(message.readBy),
            "replyTo" to message.replyTo
        )
        if (isChannel) values["publicText"] = text
        else {
            values["ciphertext"] = message.ciphertext
            values["iv"] = message.iv
        }
        database.getReference("messages/${chat.id}/$messageId").setValue(values).await()
        database.getReference("chats/${chat.id}").updateChildren(
            mapOf("updatedAt" to now, "deletedFor" to emptyMap<String, Any>())
        ).await()
        runCatching { setTyping(profile, chat, false) }
        return message
    }


    suspend fun sendAttachment(
        profile: QuartaProfile,
        chat: ChatItem,
        attachment: ChatAttachment,
        caption: String = "",
        replyTo: String? = null
    ): ChatMessage {
        check(attachment.url.startsWith("https://")) { "Ссылка на вложение должна использовать HTTPS" }
        check(attachment.type in setOf("photo", "video", "music", "file")) { "Неизвестный тип вложения" }
        check(chat.participants.contains(profile.uid) || chat.ownerUid == profile.uid) {
            "Вы не состоите в этой беседе"
        }
        val isChannel = chat.type == "channel"
        if (isChannel) {
            check(chat.ownerUid == profile.uid || chat.admins.contains(profile.uid)) {
                "Публиковать в канале могут только администраторы"
            }
        }

        val text = caption.trim()
        require(text.length <= 16_000) { "Подпись слишком длинная" }
        val now = System.currentTimeMillis()
        val messageId = "msg_${now}_${UUID.randomUUID().toString().take(6)}"
        val encrypted = if (!isChannel && text.isNotBlank()) {
            E2eeCrypto.encryptMessage(chatKey(profile, chat), text)
        } else null
        val message = ChatMessage(
            id = messageId,
            senderUid = profile.uid,
            ciphertext = encrypted?.ciphertext.orEmpty(),
            iv = encrypted?.iv.orEmpty(),
            publicText = if (isChannel) text else "",
            keyVersion = chat.keyVersion,
            createdAt = now,
            readBy = listOf(profile.uid),
            replyTo = replyTo,
            attachment = attachment
        )
        val values = mutableMapOf<String, Any?>(
            "id" to message.id,
            "chatId" to chat.id,
            "senderUid" to message.senderUid,
            "authorAsChannel" to isChannel,
            "createdAt" to message.createdAt,
            "keyVersion" to message.keyVersion,
            "editedAt" to null,
            "readBy" to memberMap(message.readBy),
            "replyTo" to message.replyTo,
            "attachment" to mapOf(
                "type" to attachment.type,
                "url" to attachment.url,
                "fileName" to attachment.fileName,
                "mimeType" to attachment.mimeType,
                "sizeBytes" to attachment.sizeBytes,
                "durationMs" to attachment.durationMs,
                "width" to attachment.width,
                "height" to attachment.height
            )
        )
        if (isChannel) {
            if (text.isNotBlank()) values["publicText"] = text
        } else if (encrypted != null) {
            values["ciphertext"] = encrypted.ciphertext
            values["iv"] = encrypted.iv
        }
        database.getReference("messages/${chat.id}/$messageId").setValue(values).await()
        database.getReference("chats/${chat.id}").updateChildren(
            mapOf("updatedAt" to now, "deletedFor" to emptyMap<String, Any>())
        ).await()
        return message
    }

    suspend fun editMessage(
        profile: QuartaProfile,
        chat: ChatItem,
        message: ChatMessage,
        newPlaintext: String
    ) {
        if (chat.type == "channel") {
            check(chat.ownerUid == profile.uid || chat.admins.contains(profile.uid)) {
                "Редактировать публикации могут только администраторы"
            }
        } else {
            check(message.senderUid == profile.uid) { "Можно редактировать только свои сообщения" }
        }
        val text = newPlaintext.trim()
        require(text.isNotEmpty()) { "Сообщение не может быть пустым" }
        require(text.length <= 16_000) { "Сообщение слишком длинное" }
        val now = System.currentTimeMillis()
        val updates: Map<String, Any?> = if (chat.type == "channel") {
            mapOf("publicText" to text, "ciphertext" to null, "iv" to null, "editedAt" to now)
        } else {
            val encrypted = E2eeCrypto.encryptMessage(chatKey(profile, chat, message.keyVersion), text)
            mapOf("ciphertext" to encrypted.ciphertext, "iv" to encrypted.iv, "editedAt" to now)
        }
        database.getReference("messages/${chat.id}/${message.id}").updateChildren(updates).await()
        database.getReference("chats/${chat.id}/updatedAt").setValue(now).await()
    }

    suspend fun deleteMessage(
        profile: QuartaProfile,
        chat: ChatItem,
        message: ChatMessage
    ) {
        if (chat.type == "channel") {
            check(chat.ownerUid == profile.uid || chat.admins.contains(profile.uid)) {
                "Удалять публикации могут только администраторы"
            }
        } else {
            check(message.senderUid == profile.uid) { "Можно удалить только свои сообщения" }
        }
        database.getReference("messages/${chat.id}/${message.id}").removeValue().await()
        database.getReference("chats/${chat.id}/updatedAt").setValue(System.currentTimeMillis()).await()
    }

    suspend fun toggleReaction(
        profile: QuartaProfile,
        chat: ChatItem,
        message: ChatMessage,
        emoji: String
    ) {
        val membership = database.getReference("chats/${chat.id}/participants").get().await()
        val isMember = membership.children.any { it.getValue(String::class.java) == profile.uid }
        check(isMember || chat.ownerUid == profile.uid) {
            "Подпишитесь на канал или вступите в группу, чтобы реагировать"
        }
        require(emoji in setOf("❤️", "💜", "🔥", "😂", "👍", "😮")) { "Недопустимая реакция" }
        val reference = database.getReference("messages/${chat.id}/${message.id}/reactions/${profile.uid}")
        val current = reference.get().await().getValue(String::class.java)
        if (current == emoji) reference.removeValue().await()
        else reference.setValue(emoji).await()
    }

    suspend fun decryptMessages(
        profile: QuartaProfile,
        chat: ChatItem,
        messages: List<ChatMessage>
    ): List<DecryptedMessage> {
        if (messages.isEmpty()) return emptyList()
        if (chat.type == "channel") {
            return messages.map { message ->
                DecryptedMessage(
                    message,
                    message.publicText.ifBlank { "Эта публикация создана в старом формате и здесь не поддерживается." }
                )
            }
        }
        return messages.map { message ->
            val text = if (message.ciphertext.isBlank()) {
                message.publicText
            } else {
                runCatching {
                    val versionKey = chatKey(profile, chat, message.keyVersion)
                    E2eeCrypto.decryptMessage(versionKey, message.ciphertext, message.iv)
                }.getOrElse {
                    if (message.keyVersion > chat.keyVersion) "Ключ этой версии группы недоступен"
                    else "Не удалось расшифровать сообщение"
                }
            }
            DecryptedMessage(message, text)
        }
    }

    suspend fun markMessagesRead(profile: QuartaProfile, chat: ChatItem, messages: List<ChatMessage>) {
        messages.asSequence()
            .filter { it.senderUid != profile.uid && profile.uid !in it.readBy }
            .forEach { message ->
                runCatching {
                    database.getReference("messages/${chat.id}/${message.id}/readBy/${profile.uid}")
                        .setValue(true).await()
                }
            }
    }

    private suspend fun chatKey(profile: QuartaProfile, chat: ChatItem, version: Int = chat.keyVersion): SecretKey {
        val cacheKey = "${chat.id}:$version"
        chatKeys[cacheKey]?.let { return it }
        val myPrivateKey = accounts.privateKeyFor(profile)
        val key = when (chat.type) {
            "favorites" -> E2eeCrypto.deriveSharedKey(myPrivateKey, profile.publicKeyJwkJson, chat.id)
            "direct" -> {
                val otherUid = chat.peerUid(profile.uid) ?: error("В личном чате нет второго участника")
                E2eeCrypto.deriveSharedKey(myPrivateKey, loadPublicJwk(otherUid), chat.id)
            }
            "group" -> {
                val archive = chat.keyVersions[version]
                val wrapped = if (version == chat.keyVersion) {
                    chat.encryptedKeys[profile.uid]
                } else {
                    archive?.members?.get(profile.uid)
                } ?: error("Для этой версии группы у аккаунта нет ключа")
                val issuerUid = if (version == chat.keyVersion) {
                    chat.keyIssuerUid.ifBlank { chat.ownerUid }
                } else {
                    archive?.issuerUid ?: chat.ownerUid
                }
                val issuerPublicKey = if (issuerUid == profile.uid) profile.publicKeyJwkJson else loadPublicJwk(issuerUid)
                E2eeCrypto.unwrapChatKeyForMember(
                    E2eeCrypto.EncryptedMessage(wrapped.ciphertext, wrapped.iv),
                    myPrivateKey,
                    issuerPublicKey
                )
            }
            "channel" -> error("Публичные каналы не используют закрытый ключ комнаты")
            else -> error("Неизвестный тип беседы")
        }
        chatKeys[cacheKey] = key
        return key
    }

    private suspend fun loadPublicJwk(uid: String): String {
        val snapshot = database.getReference("publicProfiles/$uid/publicKeyJwk").get().await()
        check(snapshot.exists()) { "У собеседника нет публичного ключа шифрования" }
        val values = snapshot.children.associate { it.key.orEmpty() to it.value }
        val json = JSONObject()
        values.forEach { (key, value) ->
            if (key in setOf("kty", "crv", "x", "y", "ext")) {
                json.put(key, value)
            }
        }
        json.put("key_ops", JSONArray())
        return json.toString()
    }

    private fun parseChat(snapshot: DataSnapshot): ChatItem? {
        val id = snapshot.key ?: return null
        val type = snapshot.child("type").getValue(String::class.java) ?: return null
        val indexedMembers = snapshot.child("members").children
            .filter { it.getValue(Boolean::class.java) == true }
            .mapNotNull { it.key }
            .toSet()
        val legacyParticipants = snapshot.child("participants").children
            .mapNotNull { it.getValue(String::class.java) }
        val participants = if (indexedMembers.isNotEmpty()) {
            indexedMembers.toList()
        } else {
            legacyParticipants
        }
        return ChatItem(
            id = id,
            type = type,
            title = snapshot.child("title").getValue(String::class.java).orEmpty(),
            description = snapshot.child("description").getValue(String::class.java).orEmpty(),
            participants = participants,
            ownerUid = snapshot.child("ownerUid").getValue(String::class.java).orEmpty(),
            admins = snapshot.child("admins").children.mapNotNull { it.getValue(String::class.java) },
            updatedAt = snapshot.child("updatedAt").getValue(Long::class.java) ?: 0L,
            isVerified = snapshot.child("verified").getValue(Boolean::class.java) == true,
            nickname = snapshot.child("nickname").getValue(String::class.java).orEmpty(),
            nicknameLower = snapshot.child("nicknameLower").getValue(String::class.java).orEmpty(),
            keyIssuerUid = snapshot.child("keyIssuerUid").getValue(String::class.java).orEmpty(),
            encryptedKeys = snapshot.child("encryptedKeys").children.associate { member ->
                member.key.orEmpty() to EncryptedKeyPackage(
                    ciphertext = member.child("ciphertext").getValue(String::class.java).orEmpty(),
                    iv = member.child("iv").getValue(String::class.java).orEmpty()
                )
            }.filterValues { it.ciphertext.isNotBlank() && it.iv.isNotBlank() },
            keyVersion = snapshot.child("keyVersion").getValue(Int::class.java) ?: 1,
            keyVersions = snapshot.child("keyVersions").children.mapNotNull { versionSnapshot ->
                val version = versionSnapshot.key?.toIntOrNull() ?: return@mapNotNull null
                val members = versionSnapshot.child("members").children.associate { member ->
                    member.key.orEmpty() to EncryptedKeyPackage(
                        ciphertext = member.child("ciphertext").getValue(String::class.java).orEmpty(),
                        iv = member.child("iv").getValue(String::class.java).orEmpty()
                    )
                }.filterValues { it.ciphertext.isNotBlank() && it.iv.isNotBlank() }
                version to GroupKeyVersion(
                    issuerUid = versionSnapshot.child("issuerUid").getValue(String::class.java).orEmpty(),
                    members = members
                )
            }.toMap(),
            memberUids = indexedMembers.ifEmpty { legacyParticipants.toSet() }
        )
    }

    private fun parseMessage(snapshot: DataSnapshot): ChatMessage? {
        val id = snapshot.key ?: return null
        val senderUid = snapshot.child("senderUid").getValue(String::class.java) ?: return null
        val ciphertext = snapshot.child("ciphertext").getValue(String::class.java).orEmpty()
        val iv = snapshot.child("iv").getValue(String::class.java).orEmpty()
        val publicText = snapshot.child("publicText").getValue(String::class.java).orEmpty()
        val attachmentSnapshot = snapshot.child("attachment")
        val attachment = if (attachmentSnapshot.exists()) {
            val url = attachmentSnapshot.child("url").getValue(String::class.java).orEmpty()
            val type = attachmentSnapshot.child("type").getValue(String::class.java).orEmpty()
            if (url.startsWith("https://") && type in setOf("photo", "video", "music", "file")) {
                ChatAttachment(
                    type = type,
                    url = url,
                    fileName = attachmentSnapshot.child("fileName").getValue(String::class.java).orEmpty(),
                    mimeType = attachmentSnapshot.child("mimeType").getValue(String::class.java).orEmpty(),
                    sizeBytes = attachmentSnapshot.child("sizeBytes").getValue(Long::class.java) ?: 0L,
                    durationMs = attachmentSnapshot.child("durationMs").getValue(Long::class.java) ?: 0L,
                    width = attachmentSnapshot.child("width").getValue(Int::class.java) ?: 0,
                    height = attachmentSnapshot.child("height").getValue(Int::class.java) ?: 0
                )
            } else null
        } else null
        if (ciphertext.isBlank() && publicText.isBlank() && attachment == null) return null
        return ChatMessage(
            id = id,
            senderUid = senderUid,
            ciphertext = ciphertext,
            iv = iv,
            publicText = publicText,
            keyVersion = snapshot.child("keyVersion").getValue(Int::class.java) ?: 1,
            createdAt = snapshot.child("createdAt").getValue(Long::class.java) ?: 0L,
            editedAt = snapshot.child("editedAt").getValue(Long::class.java),
            readBy = snapshot.child("readBy").children.mapNotNull { child ->
                when (child.getValue()) {
                    true -> child.key
                    is String -> child.getValue(String::class.java)
                    else -> null
                }
            }.ifEmpty {
                snapshot.child("readBy").children.mapNotNull { it.getValue(String::class.java) }
            },
            replyTo = snapshot.child("replyTo").getValue(String::class.java),
            reactions = snapshot.child("reactions").children.mapNotNull { child ->
                val uid = child.key
                val emoji = child.getValue(String::class.java)
                if (uid != null && emoji != null) uid to emoji else null
            }.toMap(),
            attachment = attachment
        )
    }
}
