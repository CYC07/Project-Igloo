// app/src/main/java/com/igloo/focusapp/data/FirebaseManager.kt
package com.igloo.focusapp.data

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions

object FirebaseManager {

    val auth: FirebaseAuth by lazy { FirebaseAuth.getInstance() }
    val db: FirebaseFirestore by lazy { FirebaseFirestore.getInstance() }

    val currentUser  get() = auth.currentUser
    val isLoggedIn   get() = currentUser != null
    val userEmail    get() = currentUser?.email ?: ""
    val userUid      get() = currentUser?.uid ?: ""

    // ── Auth ──────────────────────────────────────────────────────────────────

    fun signUp(email: String, password: String, cb: (Boolean, String?) -> Unit) {
        auth.createUserWithEmailAndPassword(email, password)
            .addOnSuccessListener { result ->
                val uid = result.user?.uid ?: run { cb(true, null); return@addOnSuccessListener }
                // Create user profile document in Firestore
                db.collection("users").document(uid)
                    .set(mapOf(
                        "email"   to email,
                        "friends" to emptyMap<String, String>()
                    ))
                    .addOnCompleteListener { cb(true, null) }
            }
            .addOnFailureListener { e -> cb(false, friendlyError(e.message)) }
    }

    fun signIn(email: String, password: String, cb: (Boolean, String?) -> Unit) {
        auth.signInWithEmailAndPassword(email, password)
            .addOnSuccessListener { cb(true, null) }
            .addOnFailureListener { e -> cb(false, friendlyError(e.message)) }
    }

    fun signInWithGoogle(idToken: String, cb: (Boolean, String?) -> Unit) {
        val credential = GoogleAuthProvider.getCredential(idToken, null)
        auth.signInWithCredential(credential)
            .addOnSuccessListener { result ->
                val uid   = result.user?.uid   ?: run { cb(true, null); return@addOnSuccessListener }
                val email = result.user?.email ?: ""
                // Upsert user doc — merge so existing friends are preserved
                db.collection("users").document(uid)
                    .set(mapOf("email" to email), SetOptions.merge())
                    .addOnCompleteListener { cb(true, null) }
            }
            .addOnFailureListener { e -> cb(false, friendlyError(e.message)) }
    }

    fun signOut() = auth.signOut()

    // ── Friends (Firestore) ───────────────────────────────────────────────────
    // Friends stored as:  users/{uid}.friends = { friendUid: friendEmail, ... }

    fun addFriendByEmail(friendEmail: String, cb: (Boolean, String?) -> Unit) {
        val uid     = userUid.ifEmpty { return cb(false, "Not logged in") }
        val myEmail = userEmail.ifEmpty { return cb(false, "Not logged in") }

        if (friendEmail.equals(myEmail, ignoreCase = true)) {
            return cb(false, "You can't add yourself")
        }

        db.collection("users")
            .whereEqualTo("email", friendEmail)
            .limit(1)
            .get()
            .addOnSuccessListener { snap ->
                if (snap.isEmpty) return@addOnSuccessListener cb(false, "No account found with that email")
                val friendUid = snap.documents[0].id
                db.collection("users").document(uid)
                    .update("friends.$friendUid", friendEmail)
                    .addOnSuccessListener { cb(true, null) }
                    .addOnFailureListener { e -> cb(false, e.localizedMessage) }
            }
            .addOnFailureListener { e -> cb(false, e.localizedMessage) }
    }

    fun removeFriend(friendUid: String, cb: (Boolean) -> Unit) {
        val uid = userUid.ifEmpty { return cb(false) }
        db.collection("users").document(uid)
            .update("friends.$friendUid", FieldValue.delete())
            .addOnSuccessListener { cb(true) }
            .addOnFailureListener { cb(false) }
    }

    /** Syncs the current user's village and stats to Firestore for friends to see */
    fun syncUserData(inhabitants: Int, totalMinutes: Int, unlockedIgloos: List<String>) {
        val uid = userUid.ifEmpty { return }
        db.collection("users").document(uid).set(
            mapOf(
                "stats" to mapOf(
                    "inhabitants" to inhabitants,
                    "totalMinutes" to totalMinutes
                ),
                "unlockedIgloos" to unlockedIgloos,
                "lastUpdated" to FieldValue.serverTimestamp()
            ),
            SetOptions.merge()
        )
    }

    /** Returns stats and village data for a given friend UID */
    fun getFriendData(friendUid: String, cb: (Map<String, Any>?) -> Unit) {
        db.collection("users").document(friendUid).get()
            .addOnSuccessListener { doc ->
                cb(doc.data)
            }
            .addOnFailureListener { cb(null) }
    }

    /** Returns map of uid → email for current user's friends */
    fun getFriends(cb: (Map<String, String>) -> Unit) {
        val uid = userUid.ifEmpty { return cb(emptyMap()) }
        db.collection("users").document(uid).get()
            .addOnSuccessListener { doc ->
                @Suppress("UNCHECKED_CAST")
                val friends = (doc.get("friends") as? Map<String, String>) ?: emptyMap()
                cb(friends)
            }
            .addOnFailureListener { cb(emptyMap()) }
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private fun friendlyError(msg: String?): String = when {
        msg == null                        -> "Something went wrong"
        "password" in msg.lowercase()      -> "Incorrect password"
        "no user" in msg.lowercase()       -> "No account found with that email"
        "email" in msg.lowercase()         -> "Invalid email address"
        "network" in msg.lowercase()       -> "No internet connection"
        "already in use" in msg.lowercase() -> "An account already exists with that email"
        else                               -> msg
    }
}