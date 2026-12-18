package com.quarta.app.data

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.MutableData
import com.google.firebase.database.Transaction
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import kotlin.coroutines.resume

data class QuartaProfile(
    val uid: String,
    val nickname: String,
    val firstName: String,
    val lastName: String,
    val bio: String,
    val profileColor: String = "#487898",
    val emojiStatus: String = "",
    val customStatus: String = "",
    val personalChannelId: String = "",
    val subscription: String = "free",
    val phoneNumber: String = "",
    val isOwner: Boolean = false
) {
    val displayName: String
        get() = listOf(firstName, lastName).filter { it.isNotBlank() }.joinToString(" ").ifBlank { nickname }
}

/**
 * Each username gets an independent named FirebaseApp. FirebaseAuth persists
 * each app's credential state separately, so switching accounts does not
 * silently sign the previous account out.
 */
class AccountRepository(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("quarta_account_registry", Context.MODE_PRIVATE)

    fun savedAccounts(): List<String> = prefs.getStringSet("usernames", emptySet()).orEmpty().toList().sorted()

    private fun rememberAccount(username: String) {
        val names = prefs.getStringSet("usernames", emptySet()).orEmpty().toMutableSet()
        names += username.lowercase()
        prefs.edit().putStringSet("usernames", names).apply()
    }

    private fun forgetAccount(username: String) {
        val names = prefs.getStringSet("usernames", emptySet()).orEmpty().toMutableSet()
        names.remove(username.lowercase())
        prefs.edit().putStringSet("usernames", names).apply()
    }

    private fun firebaseApp(username: String): FirebaseApp {
        val appName = "quarta_" + username.lowercase().replace(Regex("[^a-z0-9_]"), "_")
        FirebaseApp.getApps(appContext).firstOrNull { it.name == appName }?.let { return it }
        // Public client identifiers carried over from the supplied Quarta HTML.
        // Never embed service-account keys or provider API secrets in the app.
        val options = FirebaseOptions.Builder()
            .setApiKey("AIzaSyA90N8ybGMnizd9mkjqbJGcK-0Gk5xGO7k")
            .setApplicationId("1:719113723310:web:1eba80183698e814847c3f")
            .setProjectId("quarta-b5f4f")
            .setDatabaseUrl("https://quarta-b5f4f-default-rtdb.firebaseio.com")
            .setStorageBucket("quarta-b5f4f.firebasestorage.app")
            .build()
        return FirebaseApp.initializeApp(appContext, options, appName)
            ?: error("Не удалось инициализировать Firebase")
    }

    private fun emailFor(username: String) = "${username.lowercase()}@quarta-app.com"

    private fun validateUsername(raw: String): String {
        val username = raw.trim().removePrefix("@").lowercase()
        require(username.matches(Regex("[a-z0-9_]{3,15}"))) {
            "Логин: 3–15 символов, латинские буквы, цифры или _"
        }
        return username
    }

    suspend fun signIn(rawUsername: String, password: String): QuartaProfile {
        val username = validateUsername(rawUsername)
        check(savedAccounts().contains(username) || savedAccounts().size < 5) { "Можно сохранить не более пяти аккаунтов на устройстве" }
        require(password.isNotBlank()) { "Введите пароль" }
        val app = firebaseApp(username)
        val auth = FirebaseAuth.getInstance(app)
        auth.signInWithEmailAndPassword(emailFor(username), password).await()
        val profile = loadProfile(app, auth)
        rememberAccount(username)
        return profile
    }

    suspend fun createAccount(
        rawUsername: String,
        password: String,
        firstName: String,
        lastName: String
    ): QuartaProfile {
        val username = validateUsername(rawUsername)
        check(savedAccounts().size < 5) { "Можно сохранить не более пяти аккаунтов на устройстве" }
        require(password.length >= 6) { "Пароль должен содержать не менее 6 символов" }
        require(firstName.isNotBlank()) { "Укажите имя" }
        val app = firebaseApp(username)
        val auth = FirebaseAuth.getInstance(app)
        val user = auth.createUserWithEmailAndPassword(emailFor(username), password).await().user
            ?: error("Firebase не вернул созданный аккаунт")
        val uid = user.uid
        val database = FirebaseDatabase.getInstance(app)
        try {
            check(claimNickname(database, username, uid)) { "Имя пользователя уже занято" }
            val profile = QuartaProfile(uid, username, firstName.trim(), lastName.trim(), "")
            database.getReference("users/$uid").setValue(profile.toFirebaseMap()).await()

            if (username == "quarta") {
                check(claimOwner(database, uid)) {
                    "Системный аккаунт @quarta уже закреплён за другим UID. Регистрация остановлена."
                }
            }
            rememberAccount(username)
            return profile.copy(isOwner = username == "quarta")
        } catch (error: Throwable) {
            runCatching { auth.currentUser?.delete()?.await() }
            throw error
        }
    }

    suspend fun switchTo(rawUsername: String): QuartaProfile {
        val username = validateUsername(rawUsername)
        val app = firebaseApp(username)
        val auth = FirebaseAuth.getInstance(app)
        check(auth.currentUser != null) { "Сессия @${username} не найдена. Войдите в аккаунт заново." }
        return loadProfile(app, auth)
    }

    suspend fun updateProfile(
        current: QuartaProfile,
        firstName: String,
        lastName: String,
        bio: String
    ): QuartaProfile {
        require(firstName.isNotBlank()) { "Имя не может быть пустым" }
        val app = firebaseApp(current.nickname)
        val auth = FirebaseAuth.getInstance(app)
        val database = FirebaseDatabase.getInstance(app)
        check(auth.currentUser?.uid == current.uid) { "Сессия аккаунта изменилась" }
        val updated = current.copy(firstName = firstName.trim(), lastName = lastName.trim(), bio = bio.trim())
        database.getReference("users/${current.uid}").updateChildren(
            mapOf("firstName" to updated.firstName, "lastName" to updated.lastName, "bio" to updated.bio)
        ).await()
        return updated
    }

    suspend fun signOut(username: String) {
        runCatching { FirebaseAuth.getInstance(firebaseApp(username)).signOut() }
        forgetAccount(username)
    }

    suspend fun signOutAll() {
        savedAccounts().forEach { name -> runCatching { FirebaseAuth.getInstance(firebaseApp(name)).signOut() } }
        prefs.edit().remove("usernames").apply()
    }

    private suspend fun loadProfile(app: FirebaseApp, auth: FirebaseAuth): QuartaProfile {
        val user = auth.currentUser ?: error("Нет активной сессии")
        val db = FirebaseDatabase.getInstance(app)
        val snapshot = db.getReference("users/${user.uid}").get().await()
        check(snapshot.exists()) { "Профиль не найден в базе Quarta" }
        val ownerUid = db.getReference("system/ownerUid").get().await().getValue(String::class.java)
        return QuartaProfile(
            uid = user.uid,
            nickname = snapshot.child("nickname").getValue(String::class.java).orEmpty(),
            firstName = snapshot.child("firstName").getValue(String::class.java).orEmpty(),
            lastName = snapshot.child("lastName").getValue(String::class.java).orEmpty(),
            bio = snapshot.child("bio").getValue(String::class.java).orEmpty(),
            profileColor = snapshot.child("profileColor").getValue(String::class.java) ?: "#487898",
            emojiStatus = snapshot.child("emojiStatus").getValue(String::class.java).orEmpty(),
            customStatus = snapshot.child("customStatus/text").getValue(String::class.java).orEmpty(),
            personalChannelId = snapshot.child("personalChannelId").getValue(String::class.java).orEmpty(),
            subscription = snapshot.child("subscription").getValue(String::class.java) ?: "free",
            phoneNumber = snapshot.child("phoneNumber").getValue(String::class.java).orEmpty(),
            isOwner = ownerUid == user.uid
        )
    }

    private suspend fun claimNickname(db: FirebaseDatabase, username: String, uid: String): Boolean =
        suspendCancellableCoroutine { continuation ->
            db.getReference("nicknames/$username").runTransaction(object : Transaction.Handler {
                override fun doTransaction(data: MutableData): Transaction.Result {
                    val existingUid = data.child("uid").getValue(String::class.java)
                    if (existingUid == null || existingUid == uid) {
                        data.value = mapOf("uid" to uid, "nickname" to username)
                        return Transaction.success(data)
                    }
                    return Transaction.abort()
                }
                override fun onComplete(error: DatabaseError?, committed: Boolean, snapshot: DataSnapshot?) {
                    if (continuation.isActive) {
                        if (error != null) continuation.resumeWith(Result.failure(error.toException()))
                        else continuation.resume(committed && snapshot?.child("uid")?.getValue(String::class.java) == uid)
                    }
                }
            }, false)
        }

    private suspend fun claimOwner(db: FirebaseDatabase, uid: String): Boolean =
        suspendCancellableCoroutine { continuation ->
            db.getReference("system/ownerUid").runTransaction(object : Transaction.Handler {
                override fun doTransaction(data: MutableData): Transaction.Result {
                    val current = data.getValue(String::class.java)
                    return when {
                        current == null -> { data.value = uid; Transaction.success(data) }
                        current == uid -> Transaction.success(data)
                        else -> Transaction.abort()
                    }
                }
                override fun onComplete(error: DatabaseError?, committed: Boolean, snapshot: DataSnapshot?) {
                    if (continuation.isActive) {
                        if (error != null) continuation.resumeWith(Result.failure(error.toException()))
                        else continuation.resume(committed && snapshot?.getValue(String::class.java) == uid)
                    }
                }
            }, false)
        }

    private fun QuartaProfile.toFirebaseMap(): Map<String, Any?> = mapOf(
        "uid" to uid,
        "nickname" to nickname,
        "nicknameLower" to nickname.lowercase(),
        "firstName" to firstName,
        "lastName" to lastName,
        "bio" to bio,
        "subscription" to subscription,
        "emojiStatus" to emojiStatus,
        "profileColor" to profileColor,
        "customStatus" to null,
        "personalChannelId" to personalChannelId,
        "hideLastSeen" to false,
        "online" to true,
        "lastSeen" to System.currentTimeMillis(),
        "wallpaper" to "chat-wallpaper-default",
        "palette" to "violet",
        "themeMode" to "dark",
        "onlyContactsCanMessage" to false,
        "contacts" to emptyList<String>(),
        "pinnedChats" to listOf("favorites_$uid"),
        "createdAt" to System.currentTimeMillis()
    )
}
