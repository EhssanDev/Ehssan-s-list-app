package dev.ehssan.ehssanslist

import android.accounts.Account
import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.UserRecoverableAuthException
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInAccount
import com.google.android.gms.auth.api.signin.GoogleSignInClient
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope

/** Signs in with Google and gets an OAuth access token scoped just to Blogger — nothing else
 *  about the account is read or stored. */
object Auth {

    private const val BLOGGER_SCOPE = "https://www.googleapis.com/auth/blogger"
    const val TOKEN_SCOPE = "oauth2:$BLOGGER_SCOPE"

    /** Set whenever fromSignInResult() fails, so the caller can show *why* instead of just
     *  silently failing (or, as before this fix, crashing — see below). */
    var lastErrorCode: Int? = null
        private set

    fun client(ctx: Context): GoogleSignInClient {
        val options = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestEmail()
            .requestScopes(Scope(BLOGGER_SCOPE))
            .build()
        return GoogleSignIn.getClient(ctx, options)
    }

    fun lastAccount(ctx: Context): GoogleSignInAccount? = GoogleSignIn.getLastSignedInAccount(ctx)

    /** GoogleSignIn.getSignedInAccountFromIntent(data).result THROWS the underlying
     *  ApiException when sign-in failed or was cancelled, instead of returning null — leaving
     *  that uncaught is exactly what was crashing the app the instant an account was picked. */
    fun fromSignInResult(data: Intent?): GoogleSignInAccount? {
        lastErrorCode = null
        return try {
            GoogleSignIn.getSignedInAccountFromIntent(data).getResult(ApiException::class.java)
        } catch (e: ApiException) {
            lastErrorCode = e.statusCode
            null
        }
    }

    /** Blocking — call from a background thread. May throw UserRecoverableAuthException, whose
     *  `.intent` the caller should launch to let the user grant consent, then retry once. */
    fun fetchAccessToken(ctx: Context, account: Account): String =
        GoogleAuthUtil.getToken(ctx, account, TOKEN_SCOPE)
}
