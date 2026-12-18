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
    val isVerified: Boolean = false
) {
    fun peerUid(myUid: String): String? =
        if (type == "direct") participants.firstOrNull { it != myUid } else null
}

data class ChatMessage(
    val id: String,
    val senderUid: String,
    val ciphertext: String,
    val iv: String,
    val createdAt: Long,
    val editedAt: Long? = null,
    val readBy: List<String> = emptyList(),
    val replyTo: String? = null,
    val replyToPreview: String? = null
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

    suspend fun sendText(
        profile: QuartaProfile,
        chat: ChatItem,
        plaintext: String,
        replyTo: String? = null,
        replyPreview: String? = null
    ): ChatMessage {
        val text = plaintext.trim()
        require(text.isNotEmpty()) { "Сообщение пустое" }
        require(text.length <= 16_000) { "Сообщение слишком длинное" }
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
            replyTo = replyTo,
            replyToPreview = replyPreview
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
                "replyTo" to message.replyTo,
                "replyToPreview" to message.replyToPreview
            )
        ).await()

        database.getReference("chats/${chat.id}").updateChildren(
            mapOf(
                "updatedAt" to now,
                "deletedFor" to emptyMap<String, Any>()
            )
        ).await()
        return message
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
        val otherPublicJwk = when (chat.type) {
            "favorites" -> profile.publicKeyJwkJson
            "direct" -> {
                val otherUid = chat.peerUid(profile.uid) ?: error("В личном чате нет второго участника")
                loadPublicJwk(otherUid)
            }
            else -> error("Ключи групп и каналов будут подключены отдельным этапом")
        }
        val key = E2eeCrypto.deriveSharedKey(
            accounts.privateKeyFor(profile),
            otherPublicJwk,
            chat.id
        )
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
            isVerified = snapshot.child("verified").getValue(Boolean::class.java) == true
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
            replyToPreview = snapshot.child("replyToPreview").getValue(String::class.java)
        )
    }
}
