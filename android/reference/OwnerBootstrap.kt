package com.quarta.reference

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.MutableData
import com.google.firebase.database.Transaction

/**
 * Claims the Quarta Owner slot for the one Firebase Auth identity reserved by
 * the @quarta username in the existing HTML registration scheme:
 * quarta@quarta-app.com.
 *
 * The Realtime Database rule in firebase/owner-bootstrap.rules.fragment.json
 * is the security boundary. This client transaction alone is NOT security.
 */
object OwnerBootstrap {
    const val OWNER_NICKNAME = "quarta"
    const val OWNER_AUTH_EMAIL = "quarta@quarta-app.com"
    private const val OWNER_UID_PATH = "system/ownerUid"

    /**
     * Call only after Firebase Auth successfully creates/signs in the account
     * and after the user's ordinary profile has been written.
     *
     * Result:
     * - true  = this authenticated UID is the permanent Owner
     * - false = the slot is already held by a different UID, or this is not
     *           the reserved Firebase Auth email
     * - failure = Firebase/network/rules error
     *
     * Calling it again for the same UID is intentionally idempotent.
     */
    fun claimFirstOwner(
        auth: FirebaseAuth,
        database: FirebaseDatabase,
        onComplete: (Result<Boolean>) -> Unit
    ) {
        val user = auth.currentUser
        if (user == null) {
            onComplete(Result.failure(IllegalStateException("Firebase user is not signed in")))
            return
        }

        if (!user.email.equals(OWNER_AUTH_EMAIL, ignoreCase = true)) {
            onComplete(Result.success(false))
            return
        }

        database.getReference(OWNER_UID_PATH).runTransaction(
            object : Transaction.Handler {
                override fun doTransaction(currentData: MutableData): Transaction.Result {
                    val currentOwnerUid = currentData.getValue(String::class.java)

                    return when {
                        currentOwnerUid == null -> {
                            currentData.value = user.uid
                            Transaction.success(currentData)
                        }
                        currentOwnerUid == user.uid -> {
                            // Safe retry after an interrupted registration.
                            Transaction.success(currentData)
                        }
                        else -> Transaction.abort()
                    }
                }

                override fun onComplete(
                    error: DatabaseError?,
                    committed: Boolean,
                    currentData: DataSnapshot?
                ) {
                    if (error != null) {
                        onComplete(Result.failure(error.toException()))
                        return
                    }

                    val storedOwnerUid = currentData?.getValue(String::class.java)
                    onComplete(Result.success(committed && storedOwnerUid == user.uid))
                }
            },
            false
        )
    }

    /** Use on every login; never trust a locally cached subscription field. */
    fun resolveIsOwner(
        auth: FirebaseAuth,
        database: FirebaseDatabase,
        onComplete: (Result<Boolean>) -> Unit
    ) {
        val uid = auth.currentUser?.uid
        if (uid == null) {
            onComplete(Result.success(false))
            return
        }

        database.getReference(OWNER_UID_PATH).get()
            .addOnSuccessListener { snapshot ->
                onComplete(Result.success(snapshot.getValue(String::class.java) == uid))
            }
            .addOnFailureListener { error ->
                onComplete(Result.failure(error))
            }
    }
}
