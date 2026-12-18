package com.quarta.app.data

import android.app.Activity
import android.content.Context
import android.net.Uri
import android.os.Build
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.PhoneAuthCredential
import com.google.firebase.auth.PhoneAuthOptions
import com.google.firebase.auth.PhoneAuthProvider
import com.google.firebase.FirebaseException
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.MutableData
import com.google.firebase.database.Transaction
import com.google.firebase.database.ValueEventListener
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import org.json.JSONObject
import java.security.PrivateKey
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit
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
    val customStatusExpiresAt: Long? = null,
    val personalChannelId: String = "",
    val subscription: String = "free",
    val phoneNumber: String = "",
    val phoneNumbers: List<String> = emptyList(),
    val usernames: List<String> = emptyList(),
    val avatarUrl: String = "",
    val videoAvatarUrl: String = "",
    val bannerUrl: String = "",
    val profileFrame: String = "none",
    val publicKeyJwkJson: String = "",
    val encryptedPrivateKey: String = "",
    val pbkdf2Salt: String = "",
    val pbkdf2Iv: String = "",
    val contacts: List<String> = emptyList(),
    val isOwner: Boolean = false
) {
    val displayName: String
        get() = listOf(firstName, lastName).filter { it.isNotBlank() }.joinToString(" ").ifBlank { nickname }
}

data class QuartaSession(
    val id: String,
    val deviceName: String,
    val platform: String,
    val createdAt: Long,
    val lastActiveAt: Long,
    val revoked: Boolean
)

/**
 * Each username gets an independent named FirebaseApp, hence independent
 * persisted FirebaseAuth sessions. Decrypted E2EE identity keys are held only
 * in memory and in the Android Keystore-backed LocalKeyVault.
 */
class AccountRepository(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("quarta_account_registry", Context.MODE_PRIVATE)
    private val keyVault = LocalKeyVault(appContext)
    private val imageUploader = CloudinaryImageUploader(appContext)
    private val privateKeys = mutableMapOf<String, PrivateKey>()

    fun savedAccounts(): List<String> =
        prefs.getStringSet("usernames", emptySet()).orEmpty().toList().sorted()

    fun currentSessionId(uid: String): String {
        val key = "device_session_$uid"
        val existing = prefs.getString(key, null)
        if (!existing.isNullOrBlank()) return existing
        val created = UUID.randomUUID().toString()
        prefs.edit().putString(key, created).apply()
        return created
    }

    private fun rotateSessionId(uid: String): String {
        val key = "device_session_$uid"
        val created = UUID.randomUUID().toString()
        prefs.edit().putString(key, created).apply()
        return created
    }

    suspend fun registerCurrentSession(profile: QuartaProfile): String {
        val app = firebaseApp(profile.nickname)
        val auth = FirebaseAuth.getInstance(app)
        check(auth.currentUser?.uid == profile.uid) { "Сессия аккаунта изменилась" }
        val db = FirebaseDatabase.getInstance(app)
        var sessionId = currentSessionId(profile.uid)
        var reference = db.getReference("sessions/${profile.uid}/$sessionId")
        var existing = reference.get().await()
        if (existing.child("revoked").getValue(Boolean::class.java) == true) {
            sessionId = rotateSessionId(profile.uid)
            reference = db.getReference("sessions/${profile.uid}/$sessionId")
            existing = reference.get().await()
        }
        val now = System.currentTimeMillis()
        val createdAt = existing.child("createdAt").getValue(Long::class.java) ?: now
        val deviceName = listOf(Build.MANUFACTURER, Build.MODEL)
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString(" ")
            .ifBlank { "Android device" }
        reference.setValue(
            mapOf(
                "sessionId" to sessionId,
                "deviceName" to deviceName,
                "platform" to "Android",
                "createdAt" to createdAt,
                "lastActiveAt" to now,
                "revoked" to false
            )
        ).await()
        return sessionId
    }

    suspend fun touchCurrentSession(profile: QuartaProfile) {
        FirebaseDatabase.getInstance(firebaseApp(profile.nickname))
            .getReference("sessions/${profile.uid}/${currentSessionId(profile.uid)}/lastActiveAt")
            .setValue(System.currentTimeMillis()).await()
    }

    suspend fun loadSessions(profile: QuartaProfile): List<QuartaSession> {
        val snapshot = FirebaseDatabase.getInstance(firebaseApp(profile.nickname))
            .getReference("sessions/${profile.uid}").get().await()
        return snapshot.children.mapNotNull { child ->
            val id = child.key ?: return@mapNotNull null
            QuartaSession(
                id = id,
                deviceName = child.child("deviceName").getValue(String::class.java) ?: "Неизвестное устройство",
                platform = child.child("platform").getValue(String::class.java) ?: "Unknown",
                createdAt = child.child("createdAt").getValue(Long::class.java) ?: 0L,
                lastActiveAt = child.child("lastActiveAt").getValue(Long::class.java) ?: 0L,
                revoked = child.child("revoked").getValue(Boolean::class.java) == true
            )
        }.sortedByDescending { it.lastActiveAt }
    }

    fun observeSessions(
        profile: QuartaProfile,
        onChanged: (List<QuartaSession>) -> Unit,
        onError: (Throwable) -> Unit
    ): RealtimeListener {
        val reference = FirebaseDatabase.getInstance(firebaseApp(profile.nickname))
            .getReference("sessions/${profile.uid}")
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val values = snapshot.children.mapNotNull { child ->
                    val id = child.key ?: return@mapNotNull null
                    QuartaSession(
                        id = id,
                        deviceName = child.child("deviceName").getValue(String::class.java) ?: "Неизвестное устройство",
                        platform = child.child("platform").getValue(String::class.java) ?: "Unknown",
                        createdAt = child.child("createdAt").getValue(Long::class.java) ?: 0L,
                        lastActiveAt = child.child("lastActiveAt").getValue(Long::class.java) ?: 0L,
                        revoked = child.child("revoked").getValue(Boolean::class.java) == true
                    )
                }.sortedByDescending { it.lastActiveAt }
                onChanged(values)
            }
            override fun onCancelled(error: DatabaseError) = onError(error.toException())
        }
        reference.addValueEventListener(listener)
        return RealtimeListener(reference, listener)
    }

    suspend fun revokeSession(profile: QuartaProfile, sessionId: String) {
        require(sessionId != currentSessionId(profile.uid)) { "Нельзя завершить текущую сессию отсюда" }
        val reference = FirebaseDatabase.getInstance(firebaseApp(profile.nickname))
            .getReference("sessions/${profile.uid}/$sessionId")
        check(reference.get().await().exists()) { "Сессия уже не найдена" }
        reference.updateChildren(
            mapOf(
                "revoked" to true,
                "revokedAt" to System.currentTimeMillis()
            )
        ).await()
    }

    fun observeCurrentSessionRevocation(
        profile: QuartaProfile,
        onRevoked: () -> Unit,
        onError: (Throwable) -> Unit
    ): RealtimeListener {
        val reference = FirebaseDatabase.getInstance(firebaseApp(profile.nickname))
            .getReference("sessions/${profile.uid}/${currentSessionId(profile.uid)}")
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                if (snapshot.child("revoked").getValue(Boolean::class.java) == true) onRevoked()
            }
            override fun onCancelled(error: DatabaseError) = onError(error.toException())
        }
        reference.addValueEventListener(listener)
        return RealtimeListener(reference, listener)
    }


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
        // These are the Firebase client identifiers from the original Quarta web config.
        // Firebase-only API keys are public project identifiers, not service-account secrets.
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

    fun databaseFor(profile: QuartaProfile): FirebaseDatabase =
        FirebaseDatabase.getInstance(firebaseApp(profile.nickname))

    fun privateKeyFor(profile: QuartaProfile): PrivateKey =
        privateKeys[profile.uid] ?: keyVault.load(profile.uid)?.also { privateKeys[profile.uid] = it }
        ?: error("Не удалось открыть ключ шифрования. Войдите в аккаунт с паролем ещё раз.")

    private fun emailFor(username: String) = "${username.lowercase()}@quarta-app.com"

    private fun validateUsername(raw: String): String {
        val username = raw.trim().removePrefix("@").lowercase()
        require(username.matches(Regex("[a-z0-9_]{3,15}"))) {
            "Логин: 3–15 символов, латинские буквы, цифры или _"
        }
        return username
    }

    private suspend fun resolveAuthNickname(username: String): String {
        return runCatching {
            val directory = FirebaseDatabase.getInstance(firebaseApp("username_directory"))
            val claim = directory.getReference("nicknames/$username").get().await()
            claim.child("authNickname").getValue(String::class.java)
                ?: claim.child("nickname").getValue(String::class.java)
                ?: username
        }.getOrDefault(username)
    }

    suspend fun signIn(rawUsername: String, password: String): QuartaProfile {
        val username = validateUsername(rawUsername)
        require(password.isNotBlank()) { "Введите пароль" }
        // An alias resolves to the original Firebase Auth email identity.
        // All aliases therefore open the same UID and the same persisted session.
        val authNickname = resolveAuthNickname(username)
        val app = firebaseApp(authNickname)
        val auth = FirebaseAuth.getInstance(app)
        auth.signInWithEmailAndPassword(emailFor(authNickname), password).await()
        val profile = loadProfile(app, auth)
        check(savedAccounts().contains(profile.nickname) || savedAccounts().size < 5) {
            auth.signOut()
            throw IllegalStateException("Можно сохранить не более пяти аккаунтов на устройстве")
        }

        check(
            profile.encryptedPrivateKey.isNotBlank() &&
                profile.pbkdf2Salt.isNotBlank() &&
                profile.pbkdf2Iv.isNotBlank()
        ) { "В профиле нет ключа E2EE. Этот старый аккаунт пока нельзя открыть в Android-версии." }

        // Match the source HTML: PBKDF2-HMAC-SHA256 (120,000) + AES-256-GCM.
        val privateKey = E2eeCrypto.decryptPrivateKey(
            profile.encryptedPrivateKey,
            profile.pbkdf2Salt,
            profile.pbkdf2Iv,
            password
        )
        val privateJwk = E2eeCrypto.privateKeyToJwkJson(profile, privateKey)
        keyVault.store(profile.uid, privateJwk)
        privateKeys[profile.uid] = privateKey
        syncPublicProfile(profile)
        rememberAccount(profile.nickname)
        registerCurrentSession(profile)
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
        var nicknameClaimed = false

        try {
            nicknameClaimed = claimNickname(database, username, uid, username)
            check(nicknameClaimed) { "Имя пользователя уже занято" }

            val identity = E2eeCrypto.generateIdentity(password)
            val profile = QuartaProfile(
                uid = uid,
                nickname = username,
                firstName = firstName.trim(),
                lastName = lastName.trim(),
                bio = "",
                publicKeyJwkJson = identity.publicKeyJwk,
                encryptedPrivateKey = identity.encryptedPrivateKey.encryptedPrivateKey,
                pbkdf2Salt = identity.encryptedPrivateKey.pbkdf2Salt,
                pbkdf2Iv = identity.encryptedPrivateKey.pbkdf2Iv
            )
            database.getReference("users/$uid").setValue(profile.toFirebaseMap()).await()
            syncPublicProfile(profile)

            // Persist local key material and session before the irreversible Owner claim.
            keyVault.store(uid, identity.privateKeyJwk)
            privateKeys[uid] = identity.privateKey
            registerCurrentSession(profile)

            if (username == "quarta") {
                check(claimOwner(database, uid)) {
                    "Системный аккаунт @quarta уже закреплён за другим UID. Регистрация остановлена."
                }
            }

            rememberAccount(username)
            val createdProfile = profile.copy(isOwner = username == "quarta")
            syncPublicProfile(createdProfile)
            return createdProfile
        } catch (error: Throwable) {
            keyVault.remove(uid)
            privateKeys.remove(uid)
            runCatching { database.getReference("sessions/$uid/${currentSessionId(uid)}").removeValue().await() }
            runCatching { database.getReference("users/$uid").removeValue().await() }
            if (nicknameClaimed) runCatching { releaseNickname(database, username, uid) }
            runCatching { auth.currentUser?.delete()?.await() }
            throw error
        }
    }

    suspend fun switchTo(rawUsername: String): QuartaProfile {
        val username = validateUsername(rawUsername)
        val authNickname = resolveAuthNickname(username)
        val app = firebaseApp(authNickname)
        val auth = FirebaseAuth.getInstance(app)
        check(auth.currentUser != null) { "Сессия @${username} не найдена. Войдите в аккаунт заново." }
        val profile = loadProfile(app, auth)
        check(privateKeys.containsKey(profile.uid) || keyVault.load(profile.uid) != null) {
            "Сессия @${username} сохранена, но локальный ключ не найден. Войдите снова с паролем."
        }
        syncPublicProfile(profile)
        registerCurrentSession(profile)
        return profile
    }

    suspend fun updateProfile(
        current: QuartaProfile,
        firstName: String,
        lastName: String,
        bio: String,
        profileColor: String,
        emojiStatus: String,
        customStatus: String,
        customStatusExpiresAt: Long?,
        personalChannelId: String,
        profileFrame: String
    ): QuartaProfile {
        require(firstName.isNotBlank()) { "Имя не может быть пустым" }
        require(bio.length <= 500) { "Биография слишком длинная" }
        require(customStatus.length <= 60) { "Статус слишком длинный" }
        require(profileColor.matches(Regex("^#[0-9A-Fa-f]{6}$"))) { "Некорректный цвет профиля" }
        require(profileFrame in setOf("none", "violet", "neon", "gold")) { "Неизвестная рамка профиля" }
        val app = firebaseApp(current.nickname)
        val auth = FirebaseAuth.getInstance(app)
        val database = FirebaseDatabase.getInstance(app)
        check(auth.currentUser?.uid == current.uid) { "Сессия аккаунта изменилась" }

        val normalizedStatus = customStatus.trim()
        val activeExpiry = if (normalizedStatus.isBlank()) null
            else (customStatusExpiresAt ?: (System.currentTimeMillis() + 24L * 60L * 60L * 1000L))
        val updated = current.copy(
            firstName = firstName.trim(),
            lastName = lastName.trim(),
            bio = bio.trim(),
            profileColor = profileColor,
            emojiStatus = emojiStatus,
            customStatus = normalizedStatus,
            customStatusExpiresAt = activeExpiry,
            personalChannelId = personalChannelId,
            profileFrame = profileFrame
        )
        database.getReference("users/${current.uid}").updateChildren(
            mapOf(
                "firstName" to updated.firstName,
                "lastName" to updated.lastName,
                "bio" to updated.bio,
                "profileColor" to updated.profileColor,
                "emojiStatus" to updated.emojiStatus,
                "customStatus" to if (normalizedStatus.isBlank()) null else mapOf(
                    "text" to normalizedStatus,
                    "expiresAt" to activeExpiry
                ),
                "personalChannelId" to updated.personalChannelId,
                "profileFrame" to updated.profileFrame
            )
        ).await()
        syncPublicProfile(updated)
        return updated
    }

    suspend fun signOut(username: String, removeSessionRecord: Boolean = true) {
        val app = firebaseApp(username)
        val auth = FirebaseAuth.getInstance(app)
        val uid = auth.currentUser?.uid
        if (uid != null && removeSessionRecord) {
            runCatching {
                FirebaseDatabase.getInstance(app)
                    .getReference("sessions/$uid/${currentSessionId(uid)}")
                    .removeValue().await()
            }
        }
        runCatching { auth.signOut() }
        forgetAccount(username)
        if (uid != null) {
            privateKeys.remove(uid)
            keyVault.remove(uid)
        }
    }

    suspend fun signOutAll() {
        savedAccounts().forEach { name ->
            val app = firebaseApp(name)
            val auth = FirebaseAuth.getInstance(app)
            val uid = auth.currentUser?.uid
            if (uid != null) runCatching {
                FirebaseDatabase.getInstance(app).getReference("sessions/$uid/${currentSessionId(uid)}").removeValue().await()
            }
            runCatching { auth.signOut() }
            if (uid != null) {
                privateKeys.remove(uid)
                keyVault.remove(uid)
            }
        }
        prefs.edit().remove("usernames").apply()
    }

    suspend fun loadUsernames(profile: QuartaProfile): List<String> {
        val snapshot = databaseFor(profile).getReference("users/${profile.uid}/usernames").get().await()
        return (listOf(profile.nickname) + snapshot.children.mapNotNull { it.key })
            .map { it.lowercase() }.distinct().sorted()
    }

    suspend fun addUsername(profile: QuartaProfile, rawUsername: String): List<String> {
        val username = validateUsername(rawUsername)
        val existing = loadUsernames(profile)
        require(username !in existing) { "Это имя уже добавлено" }
        require(existing.size < 5) { "К одному аккаунту можно привязать до пяти имён" }
        val db = databaseFor(profile)
        check(claimNickname(db, username, profile.uid, profile.nickname)) {
            "Имя @$username уже занято другим пользователем"
        }
        try {
            db.getReference("users/${profile.uid}/usernames/$username").setValue(true).await()
            val updated = (existing + username).distinct().sorted()
            db.getReference("publicProfiles/${profile.uid}/usernames").setValue(updated).await()
            return updated
        } catch (error: Throwable) {
            runCatching { releaseNickname(db, username, profile.uid) }
            throw error
        }
    }

    suspend fun removeUsername(profile: QuartaProfile, rawUsername: String): List<String> {
        val username = validateUsername(rawUsername)
        require(username != profile.nickname.lowercase()) { "Основное имя аккаунта удалить нельзя" }
        val existing = loadUsernames(profile)
        require(username in existing) { "Имя не найдено" }
        val db = databaseFor(profile)
        releaseNickname(db, username, profile.uid)
        db.getReference("users/${profile.uid}/usernames/$username").removeValue().await()
        val updated = existing - username
        db.getReference("publicProfiles/${profile.uid}/usernames").setValue(updated).await()
        return updated
    }

    fun requestPhoneVerification(
        activity: Activity,
        phoneNumber: String,
        onCodeSent: (String) -> Unit,
        onAutoVerified: (PhoneAuthCredential) -> Unit,
        onFailure: (Throwable) -> Unit
    ) {
        val normalized = normalizePhoneNumber(phoneNumber)
        val phoneAuth = FirebaseAuth.getInstance(firebaseApp("phone_verification"))
        val options = PhoneAuthOptions.newBuilder(phoneAuth)
            .setPhoneNumber(normalized)
            .setTimeout(60L, TimeUnit.SECONDS)
            .setActivity(activity)
            .setCallbacks(object : PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
                override fun onVerificationCompleted(credential: PhoneAuthCredential) {
                    onAutoVerified(credential)
                }
                override fun onVerificationFailed(error: FirebaseException) {
                    onFailure(error)
                }
                override fun onCodeSent(
                    verificationId: String,
                    token: PhoneAuthProvider.ForceResendingToken
                ) {
                    onCodeSent(verificationId)
                }
            })
            .build()
        PhoneAuthProvider.verifyPhoneNumber(options)
    }

    suspend fun createPhoneChallenge(profile: QuartaProfile): String {
        require(profile.phoneNumbers.size < 5) { "К одному аккаунту можно привязать до пяти номеров" }
        val auth = FirebaseAuth.getInstance(firebaseApp(profile.nickname))
        check(auth.currentUser?.uid == profile.uid) { "Сессия аккаунта изменилась" }
        val nonce = UUID.randomUUID().toString()
        databaseFor(profile).getReference("users/${profile.uid}/phoneChallenges/$nonce")
            .setValue(mapOf("createdAt" to System.currentTimeMillis()))
            .await()
        return nonce
    }

    suspend fun cancelPhoneChallenge(profile: QuartaProfile, nonce: String) {
        databaseFor(profile).getReference("users/${profile.uid}/phoneChallenges/$nonce").removeValue().await()
    }

    suspend fun verifyPhoneCode(
        profile: QuartaProfile,
        verificationId: String,
        smsCode: String,
        challengeNonce: String
    ): QuartaProfile {
        require(smsCode.matches(Regex("[0-9]{6}"))) { "Введите шестизначный код из SMS" }
        val credential = PhoneAuthProvider.getCredential(verificationId, smsCode)
        return verifyPhoneCredential(profile, credential, challengeNonce)
    }

    suspend fun verifyPhoneCredential(
        profile: QuartaProfile,
        credential: PhoneAuthCredential,
        challengeNonce: String
    ): QuartaProfile {
        require(challengeNonce.matches(Regex("[a-f0-9-]{36}"))) { "Срок подтверждения номера истёк. Запроси новый код." }
        val phoneApp = firebaseApp("phone_verification")
        val phoneAuth = FirebaseAuth.getInstance(phoneApp)
        val phoneUser = phoneAuth.signInWithCredential(credential).await().user
            ?: error("Firebase не подтвердил номер")
        val normalized = normalizePhoneNumber(phoneUser.phoneNumber.orEmpty())
        val hash = phoneHash(normalized)
        val phoneDb = FirebaseDatabase.getInstance(phoneApp)
        val mainDb = databaseFor(profile)
        val proofPath = "phoneProofs/${phoneUser.uid}/$challengeNonce"

        try {
            // The secondary Phone Auth identity writes the proof. RTDB rules
            // compare the submitted number with auth.token.phone_number and
            // require the nonce to exist under the already-authenticated UID.
            phoneDb.getReference(proofPath).setValue(
                mapOf(
                    "ownerUid" to profile.uid,
                    "number" to normalized,
                    "verifiedAt" to System.currentTimeMillis()
                )
            ).await()

            val proof = mainDb.getReference(proofPath).get().await()
            check(proof.child("ownerUid").getValue(String::class.java) == profile.uid &&
                proof.child("number").getValue(String::class.java) == normalized
            ) { "Не удалось проверить связь SMS-подтверждения с аккаунтом" }

            val verifiedAt = System.currentTimeMillis()
            mainDb.getReference("phoneIndex/$hash").setValue(
                mapOf(
                    "uid" to profile.uid,
                    "phoneAuthUid" to phoneUser.uid,
                    "nonce" to challengeNonce,
                    "verifiedAt" to verifiedAt
                )
            ).await()


            mainDb.getReference("users/${profile.uid}/phoneNumbers/$hash").setValue(
                mapOf("number" to normalized, "verifiedAt" to verifiedAt)
            ).await()
            val phones = (profile.phoneNumbers + normalized).distinct()
            return profile.copy(phoneNumbers = phones, phoneNumber = phones.firstOrNull().orEmpty())
        } finally {
            runCatching { mainDb.getReference("users/${profile.uid}/phoneChallenges/$challengeNonce").removeValue().await() }
            runCatching { mainDb.getReference(proofPath).removeValue().await() }
            // Remove the short-lived phone-only Auth identity after its proof is consumed.
            runCatching { phoneUser.delete().await() }
            runCatching { phoneAuth.signOut() }
        }
    }

    suspend fun removePhoneNumber(profile: QuartaProfile, phoneNumber: String): QuartaProfile {
        val normalized = normalizePhoneNumber(phoneNumber)
        val hash = phoneHash(normalized)
        val db = databaseFor(profile)
        require(normalized in profile.phoneNumbers) { "Номер не найден в этом аккаунте" }
        db.getReference("phoneIndex/$hash").removeValue().await()
        db.getReference("users/${profile.uid}/phoneNumbers/$hash").removeValue().await()
        val updatedPhones = profile.phoneNumbers.filterNot { it == normalized }
        return profile.copy(phoneNumbers = updatedPhones, phoneNumber = updatedPhones.firstOrNull().orEmpty())
    }

    private fun normalizePhoneNumber(raw: String): String {
        val value = raw.replace(Regex("[\\s()\\-]"), "")
        require(value.matches(Regex("^\\+[1-9][0-9]{7,14}$"))) {
            "Укажите номер в международном формате, например +9955XXXXXXXX"
        }
        return value
    }

    // E.164 digits are used as a protected RTDB key. Rules prevent other
    // accounts from reading an occupied key; there is no public phone directory.
    private fun phoneHash(value: String): String = value.removePrefix("+")

    suspend fun saveMediaCloudName(value: String) {
        val cleaned = value.trim().lowercase()
        require(cleaned.isBlank() || cleaned.matches(Regex("[a-z0-9_-]{2,40}"))) {
            "Некорректное имя Cloudinary"
        }
        imageUploader.setCloudName(cleaned)
    }

    fun mediaCloudName(): String = imageUploader.getCloudName()

    suspend fun uploadProfileImage(profile: QuartaProfile, uri: Uri, target: String): QuartaProfile {
        require(target == "avatar" || target == "banner") { "Неизвестный тип изображения" }
        val url = imageUploader.upload(uri, "image")
        val updated = if (target == "avatar") profile.copy(avatarUrl = url, videoAvatarUrl = "") else profile.copy(bannerUrl = url)
        val field = if (target == "avatar") "avatarUrl" else "bannerUrl"
        val db = databaseFor(profile)
        db.getReference("users/${profile.uid}/$field").setValue(url).await()
        db.getReference("publicProfiles/${profile.uid}/$field").setValue(url).await()
        if (target == "avatar") {
            db.getReference("users/${profile.uid}/videoAvatarUrl").removeValue().await()
            db.getReference("publicProfiles/${profile.uid}/videoAvatarUrl").removeValue().await()
        }
        return updated
    }

    suspend fun uploadProfileVideoAvatar(profile: QuartaProfile, uri: Uri): QuartaProfile {
        val url = imageUploader.upload(uri, "video")
        val db = databaseFor(profile)
        db.getReference("users/${profile.uid}/videoAvatarUrl").setValue(url).await()
        db.getReference("publicProfiles/${profile.uid}/videoAvatarUrl").setValue(url).await()
        db.getReference("users/${profile.uid}/avatarUrl").removeValue().await()
        db.getReference("publicProfiles/${profile.uid}/avatarUrl").removeValue().await()
        return profile.copy(videoAvatarUrl = url, avatarUrl = "")
    }

    suspend fun changePassword(profile: QuartaProfile, oldPassword: String, newPassword: String): QuartaProfile {
        require(oldPassword.isNotBlank()) { "Введите текущий пароль" }
        require(newPassword.length >= 8) { "Новый пароль должен содержать не менее 8 символов" }
        require(oldPassword != newPassword) { "Новый пароль должен отличаться от текущего" }
        val app = firebaseApp(profile.nickname)
        val auth = FirebaseAuth.getInstance(app)
        val user = auth.currentUser ?: error("Нет активной сессии")
        check(user.uid == profile.uid) { "Сессия аккаунта изменилась" }
        user.reauthenticate(EmailAuthProvider.getCredential(emailFor(profile.nickname), oldPassword)).await()

        val privateJwk = E2eeCrypto.privateKeyToJwkJson(profile, privateKeyFor(profile))
        val nextEnvelope = E2eeCrypto.encryptPrivateKey(privateJwk, newPassword)
        val db = FirebaseDatabase.getInstance(app).getReference("users/${profile.uid}")
        val previous = mapOf(
            "encryptedPrivateKey" to profile.encryptedPrivateKey,
            "pbkdf2Salt" to profile.pbkdf2Salt,
            "pbkdf2Iv" to profile.pbkdf2Iv
        )
        db.updateChildren(
            mapOf(
                "encryptedPrivateKey" to nextEnvelope.encryptedPrivateKey,
                "pbkdf2Salt" to nextEnvelope.pbkdf2Salt,
                "pbkdf2Iv" to nextEnvelope.pbkdf2Iv
            )
        ).await()
        try {
            user.updatePassword(newPassword).await()
        } catch (error: Throwable) {
            val rollback = runCatching { db.updateChildren(previous).await() }
            if (rollback.isFailure) {
                throw IllegalStateException(
                    "Firebase не сменил пароль, а восстановление прежнего E2EE-конверта не подтвердилось. Не выходи из этого аккаунта, пока соединение не восстановится.",
                    error
                )
            }
            throw error
        }
        return profile.copy(
            encryptedPrivateKey = nextEnvelope.encryptedPrivateKey,
            pbkdf2Salt = nextEnvelope.pbkdf2Salt,
            pbkdf2Iv = nextEnvelope.pbkdf2Iv
        )
    }

    private suspend fun loadProfile(app: FirebaseApp, auth: FirebaseAuth): QuartaProfile {
        val user = auth.currentUser ?: error("Нет активной сессии")
        val db = FirebaseDatabase.getInstance(app)
        val snapshot = db.getReference("users/${user.uid}").get().await()
        check(snapshot.exists()) { "Профиль не найден в базе Quarta" }
        val ownerUid = db.getReference("system/ownerUid").get().await().getValue(String::class.java)
        val jwk = snapshot.child("publicKeyJwk")
        val publicJwkJson = if (jwk.exists()) {
            JSONObject().apply {
                put("kty", jwk.child("kty").getValue(String::class.java) ?: "EC")
                put("crv", jwk.child("crv").getValue(String::class.java) ?: "P-256")
                put("x", jwk.child("x").getValue(String::class.java).orEmpty())
                put("y", jwk.child("y").getValue(String::class.java).orEmpty())
                put("ext", jwk.child("ext").getValue(Boolean::class.java) ?: true)
                put("key_ops", org.json.JSONArray())
            }.toString()
        } else ""

        return QuartaProfile(
            uid = user.uid,
            nickname = snapshot.child("nickname").getValue(String::class.java).orEmpty(),
            firstName = snapshot.child("firstName").getValue(String::class.java).orEmpty(),
            lastName = snapshot.child("lastName").getValue(String::class.java).orEmpty(),
            bio = snapshot.child("bio").getValue(String::class.java).orEmpty(),
            profileColor = snapshot.child("profileColor").getValue(String::class.java) ?: "#487898",
            emojiStatus = snapshot.child("emojiStatus").getValue(String::class.java).orEmpty(),
            customStatus = snapshot.child("customStatus/text").getValue(String::class.java).orEmpty().let { value ->
                val expiry = snapshot.child("customStatus/expiresAt").getValue(Long::class.java)
                if (expiry != null && expiry <= System.currentTimeMillis()) "" else value
            },
            customStatusExpiresAt = snapshot.child("customStatus/expiresAt").getValue(Long::class.java),
            personalChannelId = snapshot.child("personalChannelId").getValue(String::class.java).orEmpty(),
            subscription = snapshot.child("subscription").getValue(String::class.java) ?: "free",
            phoneNumber = snapshot.child("phoneNumber").getValue(String::class.java).orEmpty(),
            phoneNumbers = snapshot.child("phoneNumbers").children.mapNotNull { child ->
                child.child("number").getValue(String::class.java)
            }.distinct(),
            usernames = (listOf(snapshot.child("nickname").getValue(String::class.java).orEmpty()) +
                snapshot.child("usernames").children.mapNotNull { it.key }).filter { it.isNotBlank() }.distinct(),
            avatarUrl = snapshot.child("avatarUrl").getValue(String::class.java).orEmpty(),
            videoAvatarUrl = snapshot.child("videoAvatarUrl").getValue(String::class.java).orEmpty(),
            bannerUrl = snapshot.child("bannerUrl").getValue(String::class.java).orEmpty(),
            profileFrame = snapshot.child("profileFrame").getValue(String::class.java) ?: "none",
            publicKeyJwkJson = publicJwkJson,
            encryptedPrivateKey = snapshot.child("encryptedPrivateKey").getValue(String::class.java).orEmpty(),
            pbkdf2Salt = snapshot.child("pbkdf2Salt").getValue(String::class.java).orEmpty(),
            pbkdf2Iv = snapshot.child("pbkdf2Iv").getValue(String::class.java).orEmpty(),
            contacts = snapshot.child("contacts").children.mapNotNull { it.getValue(String::class.java) },
            isOwner = ownerUid == user.uid
        )
    }

    private suspend fun claimNickname(
        db: FirebaseDatabase,
        username: String,
        uid: String,
        authNickname: String = username
    ): Boolean =
        suspendCancellableCoroutine { continuation ->
            db.getReference("nicknames/$username").runTransaction(object : Transaction.Handler {
                override fun doTransaction(data: MutableData): Transaction.Result {
                    val existingUid = data.child("uid").getValue(String::class.java)
                    if (existingUid == null || existingUid == uid) {
                        data.value = mapOf("uid" to uid, "nickname" to username, "authNickname" to authNickname)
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

    private suspend fun releaseNickname(db: FirebaseDatabase, username: String, uid: String) =
        suspendCancellableCoroutine<Unit> { continuation ->
            db.getReference("nicknames/$username").runTransaction(object : Transaction.Handler {
                override fun doTransaction(data: MutableData): Transaction.Result {
                    if (data.child("uid").getValue(String::class.java) == uid) data.value = null
                    return Transaction.success(data)
                }
                override fun onComplete(error: DatabaseError?, committed: Boolean, snapshot: DataSnapshot?) {
                    if (!continuation.isActive) return
                    if (error != null) continuation.resumeWith(Result.failure(error.toException()))
                    else continuation.resume(Unit)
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

    private suspend fun syncPublicProfile(profile: QuartaProfile) {
        FirebaseDatabase.getInstance(firebaseApp(profile.nickname))
            .getReference("publicProfiles/${profile.uid}")
            .updateChildren(profile.toPublicProfileMap())
            .await()
    }

    private fun QuartaProfile.toPublicProfileMap(): Map<String, Any?> = mapOf(
        "uid" to uid,
        "nickname" to nickname,
        "nicknameLower" to nickname.lowercase(),
        "usernames" to (usernames.ifEmpty { listOf(nickname) }).distinct(),
        "avatarUrl" to avatarUrl,
        "videoAvatarUrl" to videoAvatarUrl,
        "bannerUrl" to bannerUrl,
        "profileFrame" to profileFrame,
        "firstName" to firstName,
        "lastName" to lastName,
        "bio" to bio,
        "profileColor" to profileColor,
        "emojiStatus" to emojiStatus,
        "customStatus" to if (customStatus.isBlank()) null else mapOf(
            "text" to customStatus,
            "expiresAt" to customStatusExpiresAt
        ),
        "subscription" to subscription,
        "personalChannelId" to personalChannelId,
        "publicKeyJwk" to publicKeyJwkJson.toFirebaseObject(),
        "isOwner" to isOwner,
        "updatedAt" to System.currentTimeMillis()
    )

    private fun QuartaProfile.toFirebaseMap(): Map<String, Any?> = mapOf(
        "uid" to uid,
        "nickname" to nickname,
        "nicknameLower" to nickname.lowercase(),
        "usernames" to mapOf(nickname.lowercase() to true),
        "avatarUrl" to avatarUrl,
        "videoAvatarUrl" to videoAvatarUrl,
        "bannerUrl" to bannerUrl,
        "profileFrame" to profileFrame,
        "firstName" to firstName,
        "lastName" to lastName,
        "bio" to bio,
        "subscription" to subscription,
        "emojiStatus" to emojiStatus,
        "profileColor" to profileColor,
        "customStatus" to null,
        "personalChannelId" to personalChannelId,
        "publicKeyJwk" to publicKeyJwkJson.toFirebaseObject(),
        "encryptedPrivateKey" to encryptedPrivateKey,
        "pbkdf2Salt" to pbkdf2Salt,
        "pbkdf2Iv" to pbkdf2Iv,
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

    private fun String.toFirebaseObject(): Map<String, Any?> {
        val json = JSONObject(this)
        return json.keys().asSequence().associateWith { key ->
            when (val value = json.get(key)) {
                is org.json.JSONArray -> (0 until value.length()).map { value.get(it) }
                else -> value
            }
        }
    }
}
