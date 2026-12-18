package com.quarta.app.data

import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.DatabaseReference
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import kotlinx.coroutines.tasks.await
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
    val keyIssuerUid: String = "",
    val encryptedKeys: Map<String, EncryptedKeyPackage> = emptyMap()
) {
    fun peerUid(myUid: String): String? =
        if (type == "direct") participants.firstOrNull { it != myUid } else null
}

data class EncryptedKeyPackage(val ciphertext: String, val iv: String)

data class ChatMessage(
    val id: String,
    val senderUid: String,
    val ciphertext: String,
    val iv: String,
    val createdAt: Long,
    val editedAt: Long? = null,
    val readBy: List<String> = emptyList(),
    val replyTo: String? = null,
    val reactions: Map<String, String> = emptyMap()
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
    private val listener: ValueEventListener
) {
    fun remove() = reference.removeEventListener(listener)
}

/**
 * Realtime Database adapter for the schema already used by quarta (5).html.
 * Message bodies are AES-GCM ciphertext only; this class never writes plaintext.
 */
class ChatRepository(
    private val database: FirebaseDatabase,
    private val accounts: AccountRepository
) {
    private val chatKeys = mutableMapOf<String, SecretKey>()

    suspend fun ensureFavorites(profile: QuartaProfile) {
        val reference = database.getReference("chats/favorites_${profile.uid}")
        if (reference.get().await().exists()) return
        val now = System.currentTimeMillis()
        reference.setValue(
            mapOf(
                "id" to "favorites_${profile.uid}",
                "type" to "favorites",
                "title" to "Избранное",
                "description" to "Личные заметки и сохранённые сообщения",
                "ownerUid" to profile.uid,
                "admins" to listOf(profile.uid),
                "participants" to listOf(profile.uid),
                "createdAt" to now,
                "updatedAt" to now
            )
        ).await()
    }

    fun observeChats(
        uid: String,
        onChanged: (List<ChatItem>) -> Unit,
        onError: (Throwable) -> Unit
    ): RealtimeListener {
        val reference = database.getReference("chats")
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val chats = snapshot.children.mapNotNull { child ->
                    val chat = parseChat(child) ?: return@mapNotNull null
                    val isMember = chat.participants.contains(uid) || chat.ownerUid == uid
                    val deletedForMe = child.child("deletedFor").child(uid).getValue(Boolean::class.java) == true
                    if (isMember && !deletedForMe) chat else null
                }.sortedWith(
                    compareByDescending<ChatItem> { it.type == "favorites" }
                        .thenByDescending { it.updatedAt }
                )
                onChanged(chats)
            }
            override fun onCancelled(error: DatabaseError) = onError(error.toException())
        }
        reference.addValueEventListener(listener)
        return RealtimeListener(reference, listener)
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
            val user = database.getReference("users/$peerUid").get().await()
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
        return chat.participants.mapNotNull { uid ->
            val snapshot = database.getReference("users/$uid").get().await()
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
        val snapshot = database.getReference("chats").get().await()
        return snapshot.children.mapNotNull(::parseChat)
            .filter { it.type == "channel" && it.ownerUid == profile.uid }
            .sortedBy { it.title.lowercase() }
    }

    suspend fun loadContacts(profile: QuartaProfile): List<UserSearchResult> {
        val contactSnapshot = database.getReference("users/${profile.uid}/contacts").get().await()
        val contactUids = contactSnapshot.children.mapNotNull { it.getValue(String::class.java) }
        return contactUids.mapNotNull { uid ->
            val user = database.getReference("users/$uid").get().await()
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
        val target = database.getReference("users/$targetUid").get().await()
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
        val snapshot = database.getReference("users").get().await()
        return snapshot.children.mapNotNull { user ->
            val uid = user.key ?: return@mapNotNull null
            if (uid == currentUid) return@mapNotNull null
            val nickname = user.child("nickname").getValue(String::class.java).orEmpty()
            val nicknameLower = user.child("nicknameLower").getValue(String::class.java)
                ?: nickname.lowercase()
            if (!nicknameLower.contains(term)) return@mapNotNull null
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

    suspend fun openDirectChat(profile: QuartaProfile, targetUid: String): ChatItem {
        require(targetUid != profile.uid) { "Нельзя создать личный чат с самим собой" }
        val otherSnapshot = database.getReference("users/$targetUid").get().await()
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
                    "createdAt" to now,
                    "updatedAt" to now
                )
            ).await()
        } else if (existing.child("deletedFor").child(profile.uid).getValue(Boolean::class.java) == true) {
            reference.child("deletedFor").child(profile.uid).removeValue().await()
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
                "ownerUid" to profile.uid,
                "admins" to listOf(profile.uid),
                "keyIssuerUid" to profile.uid,
                "encryptedKeys" to wrappedKeys,
                "createdAt" to now,
                "updatedAt" to now
            )
        ).await()
        return parseChat(database.getReference("chats/$chatId").get().await())
            ?: error("Не удалось создать группу")
    }

    suspend fun createChannel(
        profile: QuartaProfile,
        title: String,
        description: String = ""
    ): ChatItem {
        val cleanTitle = title.trim()
        require(cleanTitle.isNotEmpty()) { "Укажите название канала" }
        require(cleanTitle.length <= 60) { "Название слишком длинное" }

        val chatId = "channel_${UUID.randomUUID().toString().replace("-", "").take(20)}"
        val key = E2eeCrypto.generateChatKeyBase64()
        val wrappedKeys = wrapKeyForParticipants(profile, listOf(profile.uid), key)
        val now = System.currentTimeMillis()
        database.getReference("chats/$chatId").setValue(
            mapOf(
                "id" to chatId,
                "type" to "channel",
                "title" to cleanTitle,
                "description" to description.trim(),
                "participants" to listOf(profile.uid),
                "ownerUid" to profile.uid,
                "admins" to listOf(profile.uid),
                "keyIssuerUid" to profile.uid,
                "encryptedKeys" to wrappedKeys,
                "createdAt" to now,
                "updatedAt" to now
            )
        ).await()
        return parseChat(database.getReference("chats/$chatId").get().await())
            ?: error("Не удалось создать канал")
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
        require(chat.type == "group" || chat.type == "channel") { "Участников можно добавлять только в группу или канал" }
        check(chat.ownerUid == profile.uid) { "Добавлять участников может только владелец комнаты" }
        val newMembers = memberUids.distinct().filter { it !in chat.participants && it != profile.uid }
        if (newMembers.isEmpty()) return chat

        // Only the room owner holds the issuer identity for this room key.
        val roomKeyBase64 = E2eeCrypto.exportChatKeyBase64(chatKey(profile, chat))
        val issuerPrivateKey = accounts.privateKeyFor(profile)
        val keyUpdates = mutableMapOf<String, Any>()
        newMembers.forEach { uid ->
            val wrapped = E2eeCrypto.wrapChatKeyForMember(
                roomKeyBase64,
                issuerPrivateKey,
                loadPublicJwk(uid)
            )
            keyUpdates["encryptedKeys/$uid"] = mapOf(
                "ciphertext" to wrapped.ciphertext,
                "iv" to wrapped.iv
            )
        }
        val updatedParticipants = (chat.participants + newMembers).distinct()
        database.getReference("chats/${chat.id}").updateChildren(
            keyUpdates + mapOf(
                "participants" to updatedParticipants,
                "updatedAt" to System.currentTimeMillis()
            )
        ).await()
        return parseChat(database.getReference("chats/${chat.id}").get().await())
            ?: error("Не удалось обновить список участников")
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
        if (chat.type == "channel") {
            check(chat.ownerUid == profile.uid || chat.admins.contains(profile.uid)) {
                "Публиковать в канале могут только администраторы"
            }
        }

        val key = chatKey(profile, chat)
        val encrypted = E2eeCrypto.encryptMessage(key, text)
        val now = System.currentTimeMillis()
        val messageId = "msg_${now}_${UUID.randomUUID().toString().take(6)}"
        val message = ChatMessage(
            id = messageId,
            senderUid = profile.uid,
            ciphertext = encrypted.ciphertext,
            iv = encrypted.iv,
            createdAt = now,
            readBy = listOf(profile.uid),
            replyTo = replyTo
        )

        database.getReference("messages/${chat.id}/$messageId").setValue(
            mapOf(
                "id" to message.id,
                "chatId" to chat.id,
                "senderUid" to message.senderUid,
                "authorAsChannel" to (chat.type == "channel"),
                "ciphertext" to message.ciphertext,
                "iv" to message.iv,
                "createdAt" to message.createdAt,
                "editedAt" to null,
                "readBy" to message.readBy,
                "replyTo" to message.replyTo
            )
        ).await()

        database.getReference("chats/${chat.id}").updateChildren(
            mapOf(
                "updatedAt" to now,
                "deletedFor" to emptyMap<String, Any>()
            )
        ).await()
        runCatching { setTyping(profile, chat, false) }
        return message
    }

    suspend fun editMessage(
        profile: QuartaProfile,
        chat: ChatItem,
        message: ChatMessage,
        newPlaintext: String
    ) {
        check(message.senderUid == profile.uid) { "Можно редактировать только свои сообщения" }
        val text = newPlaintext.trim()
        require(text.isNotEmpty()) { "Сообщение не может быть пустым" }
        require(text.length <= 16_000) { "Сообщение слишком длинное" }
        val encrypted = E2eeCrypto.encryptMessage(chatKey(profile, chat), text)
        val now = System.currentTimeMillis()
        database.getReference("messages/${chat.id}/${message.id}").updateChildren(
            mapOf(
                "ciphertext" to encrypted.ciphertext,
                "iv" to encrypted.iv,
                "editedAt" to now
            )
        ).await()
        database.getReference("chats/${chat.id}/updatedAt").setValue(now).await()
    }

    suspend fun deleteMessage(
        profile: QuartaProfile,
        chat: ChatItem,
        message: ChatMessage
    ) {
        check(message.senderUid == profile.uid) { "Можно удалить только свои сообщения" }
        database.getReference("messages/${chat.id}/${message.id}").removeValue().await()
        database.getReference("chats/${chat.id}/updatedAt").setValue(System.currentTimeMillis()).await()
    }

    suspend fun toggleReaction(
        profile: QuartaProfile,
        chat: ChatItem,
        message: ChatMessage,
        emoji: String
    ) {
        check(chat.participants.contains(profile.uid) || chat.ownerUid == profile.uid) {
            "Вы не состоите в этой беседе"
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
        val key = chatKey(profile, chat)
        return messages.map { message ->
            val text = runCatching {
                E2eeCrypto.decryptMessage(key, message.ciphertext, message.iv)
            }.getOrElse { "Не удалось расшифровать сообщение" }
            DecryptedMessage(message, text)
        }
    }

    suspend fun markMessagesRead(profile: QuartaProfile, chat: ChatItem, messages: List<ChatMessage>) {
        messages.asSequence()
            .filter { it.senderUid != profile.uid && profile.uid !in it.readBy }
            .forEach { message ->
                val updated = (message.readBy + profile.uid).distinct()
                runCatching {
                    database.getReference("messages/${chat.id}/${message.id}/readBy")
                        .setValue(updated).await()
                }
            }
    }

    private suspend fun chatKey(profile: QuartaProfile, chat: ChatItem): SecretKey {
        chatKeys[chat.id]?.let { return it }
        val myPrivateKey = accounts.privateKeyFor(profile)
        val key = when (chat.type) {
            "favorites" -> E2eeCrypto.deriveSharedKey(myPrivateKey, profile.publicKeyJwkJson, chat.id)
            "direct" -> {
                val otherUid = chat.peerUid(profile.uid) ?: error("В личном чате нет второго участника")
                E2eeCrypto.deriveSharedKey(myPrivateKey, loadPublicJwk(otherUid), chat.id)
            }
            "group", "channel" -> {
                val wrapped = chat.encryptedKeys[profile.uid]
                    ?: error("Для этого аккаунта не найден ключ комнаты")
                val issuerUid = chat.keyIssuerUid.ifBlank { chat.ownerUid }
                val issuerPublicKey = if (issuerUid == profile.uid) profile.publicKeyJwkJson else loadPublicJwk(issuerUid)
                E2eeCrypto.unwrapChatKeyForMember(
                    E2eeCrypto.EncryptedMessage(wrapped.ciphertext, wrapped.iv),
                    myPrivateKey,
                    issuerPublicKey
                )
            }
            else -> error("Неизвестный тип беседы")
        }
        chatKeys[chat.id] = key
        return key
    }

    private suspend fun loadPublicJwk(uid: String): String {
        val snapshot = database.getReference("users/$uid/publicKeyJwk").get().await()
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
        return ChatItem(
            id = id,
            type = type,
            title = snapshot.child("title").getValue(String::class.java).orEmpty(),
            description = snapshot.child("description").getValue(String::class.java).orEmpty(),
            participants = snapshot.child("participants").children.mapNotNull { it.getValue(String::class.java) },
            ownerUid = snapshot.child("ownerUid").getValue(String::class.java).orEmpty(),
            admins = snapshot.child("admins").children.mapNotNull { it.getValue(String::class.java) },
            updatedAt = snapshot.child("updatedAt").getValue(Long::class.java) ?: 0L,
            isVerified = snapshot.child("verified").getValue(Boolean::class.java) == true,
            keyIssuerUid = snapshot.child("keyIssuerUid").getValue(String::class.java).orEmpty(),
            encryptedKeys = snapshot.child("encryptedKeys").children.associate { member ->
                member.key.orEmpty() to EncryptedKeyPackage(
                    ciphertext = member.child("ciphertext").getValue(String::class.java).orEmpty(),
                    iv = member.child("iv").getValue(String::class.java).orEmpty()
                )
            }.filterValues { it.ciphertext.isNotBlank() && it.iv.isNotBlank() }
        )
    }

    private fun parseMessage(snapshot: DataSnapshot): ChatMessage? {
        val id = snapshot.key ?: return null
        val senderUid = snapshot.child("senderUid").getValue(String::class.java) ?: return null
        val ciphertext = snapshot.child("ciphertext").getValue(String::class.java) ?: return null
        val iv = snapshot.child("iv").getValue(String::class.java) ?: return null
        return ChatMessage(
            id = id,
            senderUid = senderUid,
            ciphertext = ciphertext,
            iv = iv,
            createdAt = snapshot.child("createdAt").getValue(Long::class.java) ?: 0L,
            editedAt = snapshot.child("editedAt").getValue(Long::class.java),
            readBy = snapshot.child("readBy").children.mapNotNull { it.getValue(String::class.java) },
            replyTo = snapshot.child("replyTo").getValue(String::class.java),
            reactions = snapshot.child("reactions").children.mapNotNull { child ->
                val uid = child.key
                val emoji = child.getValue(String::class.java)
                if (uid != null && emoji != null) uid to emoji else null
            }.toMap()
        )
    }
}
