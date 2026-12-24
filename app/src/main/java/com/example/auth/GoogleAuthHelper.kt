package com.example.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Base64
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.example.R
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import com.google.firebase.auth.userProfileChangeRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject

private const val PREFS_PROFILE = "noxtone_google_profile_cache_v2"
private const val TAG = "GoogleProfile"

data class UserProfileInfo(
  val displayName: String = "",
  val email: String = "",
  val photoUrl: String = "",
)

private val _profileRevision = MutableStateFlow(0)
val profileRevision: StateFlow<Int> = _profileRevision.asStateFlow()

private fun bumpProfileRevision() {
  _profileRevision.value += 1
}

fun normalizeGooglePhotoUrl(raw: String?): String {
  val trimmed = raw?.trim().orEmpty()
  if (trimmed.isBlank()) return ""
  return if (trimmed.startsWith("http://")) {
    "https://" + trimmed.removePrefix("http://")
  } else {
    trimmed
  }
}

private fun decodeJwtClaims(jwt: String?): UserProfileInfo {
  if (jwt.isNullOrBlank()) return UserProfileInfo()
  return try {
    val parts = jwt.split(".")
    if (parts.size < 2) return UserProfileInfo()
    val decoded = Base64.decode(
      parts[1],
      Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP,
    )
    val json = JSONObject(String(decoded, Charsets.UTF_8))
    UserProfileInfo(
      displayName = json.optString("name", "").trim(),
      email = json.optString("email", "").trim(),
      photoUrl = normalizeGooglePhotoUrl(json.optString("picture", "")),
    )
  } catch (e: Exception) {
    Log.w(TAG, "Unable to parse JWT profile claims: ${e.message}")
    UserProfileInfo()
  }
}

private fun saveCachedProfile(
  context: Context,
  uid: String,
  displayName: String,
  email: String,
  photoUrl: String,
  authoritative: Boolean = false,
) {
  val prefs = context.getSharedPreferences(PREFS_PROFILE, Context.MODE_PRIVATE)
  prefs.edit().apply {
    if (displayName.isNotBlank()) putString("${uid}_name", displayName)
    if (email.isNotBlank()) putString("${uid}_email", email)
    if (photoUrl.isNotBlank()) {
      putString("${uid}_photo", normalizeGooglePhotoUrl(photoUrl))
      if (authoritative) putBoolean("${uid}_photo_fresh", true)
    }
    apply()
  }
}

private fun loadCachedProfile(context: Context, uid: String): Triple<UserProfileInfo, Boolean, Unit> {
  val prefs = context.getSharedPreferences(PREFS_PROFILE, Context.MODE_PRIVATE)
  val info = UserProfileInfo(
    displayName = prefs.getString("${uid}_name", "").orEmpty(),
    email = prefs.getString("${uid}_email", "").orEmpty(),
    photoUrl = normalizeGooglePhotoUrl(prefs.getString("${uid}_photo", "")),
  )
  val isFresh = prefs.getBoolean("${uid}_photo_fresh", false)
  return Triple(info, isFresh, Unit)
}

private fun clearCachedProfile(context: Context, uid: String?) {
  val prefs = context.getSharedPreferences(PREFS_PROFILE, Context.MODE_PRIVATE)
  if (uid.isNullOrBlank()) {
    prefs.edit().clear().apply()
  } else {
    prefs.edit()
      .remove("${uid}_name")
      .remove("${uid}_email")
      .remove("${uid}_photo")
      .remove("${uid}_photo_fresh")
      .apply()
  }
}

private fun extractFromFirebaseUser(user: FirebaseUser): UserProfileInfo {
  val googleProvider = user.providerData.firstOrNull {
    it.providerId == GoogleAuthProvider.PROVIDER_ID
  }
  val providerWithPhoto = user.providerData.firstOrNull { it.photoUrl != null }
  val providerWithName = user.providerData.firstOrNull { !it.displayName.isNullOrBlank() }
  val providerWithEmail = user.providerData.firstOrNull { !it.email.isNullOrBlank() }

  val rawPhoto = user.photoUrl?.toString()?.takeIf { it.isNotBlank() }
    ?: googleProvider?.photoUrl?.toString()?.takeIf { it.isNotBlank() }
    ?: providerWithPhoto?.photoUrl?.toString()?.takeIf { it.isNotBlank() }

  val name = user.displayName?.takeIf { it.isNotBlank() }
    ?: googleProvider?.displayName?.takeIf { it.isNotBlank() }
    ?: providerWithName?.displayName?.takeIf { it.isNotBlank() }
    ?: ""

  val email = user.email?.takeIf { it.isNotBlank() }
    ?: googleProvider?.email?.takeIf { it.isNotBlank() }
    ?: providerWithEmail?.email?.takeIf { it.isNotBlank() }
    ?: ""

  return UserProfileInfo(
    displayName = name,
    email = email,
    photoUrl = normalizeGooglePhotoUrl(rawPhoto),
  )
}

fun getImmediateUserProfile(context: Context, user: FirebaseUser): UserProfileInfo {
  val fromUser = extractFromFirebaseUser(user)
  val (fromCache, isFresh) = loadCachedProfile(context, user.uid)
  val bestPhoto = if (isFresh && fromCache.photoUrl.isNotBlank()) {
    fromCache.photoUrl
  } else {
    fromUser.photoUrl.ifBlank { fromCache.photoUrl }
  }
  return UserProfileInfo(
    displayName = fromUser.displayName.ifBlank { fromCache.displayName },
    email = fromUser.email.ifBlank { fromCache.email },
    photoUrl = bestPhoto,
  )
}

suspend fun resolveUserProfile(context: Context, user: FirebaseUser): UserProfileInfo {
  var resolved = getImmediateUserProfile(context, user)

  // Decode Firebase ID token JWT claims ("picture", "name", "email") if anything is missing.
  if (resolved.photoUrl.isBlank() || resolved.displayName.isBlank() || resolved.email.isBlank()) {
    try {
      val tokenResult = user.getIdToken(false).await()
      val jwtClaims = decodeJwtClaims(tokenResult.token)
      resolved = UserProfileInfo(
        displayName = resolved.displayName.ifBlank { jwtClaims.displayName },
        email = resolved.email.ifBlank { jwtClaims.email },
        photoUrl = resolved.photoUrl.ifBlank { jwtClaims.photoUrl },
      )
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.w(TAG, "Failed to read ID token for profile claims: ${e.message}")
    }
  }

  // Reload FirebaseUser from server and force-refresh ID token once if still missing photo or name.
  if (resolved.photoUrl.isBlank() || resolved.displayName.isBlank()) {
    try {
      user.reload().await()
      val fresh = Firebase.auth.currentUser
      if (fresh != null && fresh.uid == user.uid) {
        val fromReload = extractFromFirebaseUser(fresh)
        resolved = UserProfileInfo(
          displayName = fromReload.displayName.ifBlank { resolved.displayName },
          email = fromReload.email.ifBlank { resolved.email },
          photoUrl = fromReload.photoUrl.ifBlank { resolved.photoUrl },
        )
        if (resolved.photoUrl.isBlank() || resolved.displayName.isBlank()) {
          val freshToken = fresh.getIdToken(true).await()
          val freshClaims = decodeJwtClaims(freshToken.token)
          resolved = UserProfileInfo(
            displayName = resolved.displayName.ifBlank { freshClaims.displayName },
            email = resolved.email.ifBlank { freshClaims.email },
            photoUrl = resolved.photoUrl.ifBlank { freshClaims.photoUrl },
          )
        }
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.w(TAG, "Failed to reload Firebase user: ${e.message}")
    }
  }

  // Cache whatever we recovered for instant display next time.
  saveCachedProfile(
    context = context,
    uid = user.uid,
    displayName = resolved.displayName,
    email = resolved.email,
    photoUrl = resolved.photoUrl,
  )

  return resolved
}

private suspend fun syncAndCacheGoogleProfile(
  context: Context,
  user: FirebaseUser,
  googleCred: GoogleIdTokenCredential,
) {
  val credClaims = decodeJwtClaims(googleCred.idToken)
  // Prefer the signed HTTPS "picture" claim from Google's ID token over local content:// URIs.
  val photo = normalizeGooglePhotoUrl(
    credClaims.photoUrl.ifBlank { googleCred.profilePictureUri?.toString().orEmpty() }
  )
  val name = credClaims.displayName.ifBlank { googleCred.displayName.orEmpty() }
  val email = credClaims.email
    .ifBlank { googleCred.id }
    .ifBlank { user.email.orEmpty() }

  saveCachedProfile(
    context = context,
    uid = user.uid,
    displayName = name,
    email = email,
    photoUrl = photo,
    authoritative = photo.isNotBlank(),
  )
  bumpProfileRevision()

  val currentFirebasePhoto = user.photoUrl?.toString().orEmpty()
  val needsFirebasePhoto = photo.startsWith("https://") && photo != currentFirebasePhoto
  val needsFirebaseName = name.isNotBlank() && name != user.displayName.orEmpty()
  if (needsFirebasePhoto || needsFirebaseName) {
    try {
      val update = userProfileChangeRequest {
        if (needsFirebasePhoto) photoUri = android.net.Uri.parse(photo)
        if (needsFirebaseName) displayName = name
      }
      user.updateProfile(update).await()
      bumpProfileRevision()
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.w(TAG, "Failed to sync Google profile to FirebaseUser: ${e.message}")
    }
  }
}

fun refreshGoogleProfile(
  context: Context,
  credentialManager: CredentialManager,
  scope: CoroutineScope,
  onComplete: (String?) -> Unit,
) {
  val user = Firebase.auth.currentUser ?: run {
    onComplete("Not signed in")
    return
  }
  val activity = context.findActivity() ?: run {
    onComplete("Unable to refresh profile right now")
    return
  }
  val clientId = try {
    context.getString(R.string.default_web_client_id)
  } catch (_: Exception) {
    onComplete("Google Sign-In config missing")
    return
  }
  val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
  val request = GetCredentialRequest.Builder()
    .addCredentialOption(signInOption)
    .build()

  scope.launch {
    try {
      val cred = credentialManager.getCredential(activity, request).credential
      if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
        val googleCred = GoogleIdTokenCredential.createFrom(cred.data)
        syncAndCacheGoogleProfile(context, user, googleCred)
        onComplete(null)
      } else {
        onComplete("Unexpected Google credential response")
      }
    } catch (_: GetCredentialCancellationException) {
      onComplete(null)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.w(TAG, "Refresh Google profile failed: ${e.message}")
      onComplete(e.localizedMessage ?: "Couldn't refresh Google profile")
    }
  }
}

tailrec fun Context?.findActivity(): Activity? = when (this) {
  is Activity -> this
  is ContextWrapper -> baseContext.findActivity()
  else -> null
}

fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
  val listener = FirebaseAuth.AuthStateListener { auth ->
    trySend(auth.currentUser)
  }
  addAuthStateListener(listener)
  awaitClose { removeAuthStateListener(listener) }
}

fun attemptAutoSignIn(
  context: Context,
  credentialManager: CredentialManager,
  onAuthSuccess: () -> Unit,
  onUnauthenticated: () -> Unit,
  scope: CoroutineScope,
) {
  if (Firebase.auth.currentUser != null) {
    onAuthSuccess()
    return
  }
  val activity = context.findActivity() ?: run {
    onUnauthenticated()
    return
  }
  val clientId = try {
    context.getString(R.string.default_web_client_id)
  } catch (_: Exception) {
    onUnauthenticated()
    return
  }
  val googleIdOption = GetGoogleIdOption.Builder()
    .setFilterByAuthorizedAccounts(true)
    .setServerClientId(clientId)
    .setAutoSelectEnabled(true)
    .build()
  val request = GetCredentialRequest.Builder()
    .addCredentialOption(googleIdOption)
    .build()

  scope.launch {
    try {
      val cred = credentialManager.getCredential(activity, request).credential
      if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
        val googleCred = GoogleIdTokenCredential.createFrom(cred.data)
        val result = Firebase.auth
          .signInWithCredential(GoogleAuthProvider.getCredential(googleCred.idToken, null))
          .await()
        result.user?.let { syncAndCacheGoogleProfile(context, it, googleCred) }
        onAuthSuccess()
      } else {
        onUnauthenticated()
      }
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
      onUnauthenticated()
    }
  }
}

fun onGoogleSignInClicked(
  context: Context,
  credentialManager: CredentialManager,
  onAuthSuccess: () -> Unit,
  onAuthError: (String) -> Unit,
  scope: CoroutineScope,
  onAuthCancelled: () -> Unit = {},
) {
  val activity = context.findActivity() ?: run {
    onAuthError("Unable to launch Google Sign-In without an Activity context")
    return
  }
  val clientId = try {
    context.getString(R.string.default_web_client_id)
  } catch (_: Exception) {
    onAuthError("Google Sign-In configuration missing: default_web_client_id not found")
    return
  }
  val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
  val request = GetCredentialRequest.Builder()
    .addCredentialOption(signInOption)
    .build()

  scope.launch {
    try {
      val cred = credentialManager.getCredential(activity, request).credential
      if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
        val googleCred = GoogleIdTokenCredential.createFrom(cred.data)
        val result = Firebase.auth
          .signInWithCredential(GoogleAuthProvider.getCredential(googleCred.idToken, null))
          .await()
        result.user?.let { syncAndCacheGoogleProfile(context, it, googleCred) }
        onAuthSuccess()
      } else {
        onAuthError("Unexpected credential type returned")
      }
    } catch (e: GetCredentialCancellationException) {
      Log.w("Auth", "Google Sign-In flow cancelled or dismissed: ${e.message}", e)
      onAuthCancelled()
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.e("Auth", "Google Sign-In failed", e)
      onAuthError(e.localizedMessage ?: "Sign in failed. Please try again.")
    }
  }
}

fun signOutUser(
  credentialManager: CredentialManager,
  scope: CoroutineScope,
  context: Context? = null,
  onComplete: () -> Unit = {},
) {
  scope.launch {
    withContext(NonCancellable) {
      val uid = Firebase.auth.currentUser?.uid
      try {
        credentialManager.clearCredentialState(ClearCredentialStateRequest())
      } catch (e: Exception) {
        Log.w("Auth", "Failed to clear credential state: ${e.message}")
      } finally {
        context?.let { clearCachedProfile(it, uid) }
        Firebase.auth.signOut()
        bumpProfileRevision()
        onComplete()
      }
    }
  }
}
