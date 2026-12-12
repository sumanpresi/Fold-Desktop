package com.folddesk.os.gdrive

/**
 * Plain-language messages for Google Drive sign-in failures. Google's real status code is kept, so a problem
 * like an unregistered signing key (DEVELOPER_ERROR 10) is named instead of looking like "cancelled".
 */
object GoogleSignInErrors {
    // com.google.android.gms.common.api.CommonStatusCodes values.
    const val SIGN_IN_REQUIRED = 4
    const val NETWORK_ERROR = 7
    const val INTERNAL_ERROR = 8
    const val DEVELOPER_ERROR = 10
    const val CANCELED = 16

    const val PACKAGE = "com.folddesk.os"

    /** "AB:CD:..." from raw digest bytes. */
    fun fingerprint(digest: ByteArray): String = digest.joinToString(":") { "%02X".format(it) }

    /**
     * Message after Google's consent screen or the authorize call.
     * [statusCode] null with [userCancelled] true = the user backed out; null otherwise = no detail available.
     */
    fun message(email: String, statusCode: Int?, userCancelled: Boolean, appSha1: String?): String = when {
        statusCode == DEVELOPER_ERROR ->
            "Google rejected FoldDesk for $email (DEVELOPER_ERROR 10): this FoldDesk's signing key isn't registered in your Google Cloud project. " +
                "In Google Cloud → APIs & Services → Credentials, create an Android OAuth client with package $PACKAGE and SHA-1 " +
                (appSha1 ?: "(FoldDesk's SHA-1)") + ", then try again in a few minutes."
        statusCode == NETWORK_ERROR -> "Google Drive sign-in for $email failed: no connection to Google (network error 7). Check the internet and try again."
        statusCode == CANCELED || (statusCode == null && userCancelled) -> "Google Drive sign-in for $email was cancelled."
        statusCode == SIGN_IN_REQUIRED -> "Google asked to sign in to $email again on this phone (code 4). Open Settings → Accounts, check the account, then try again."
        statusCode != null -> "Google Drive sign-in for $email failed (Google status code $statusCode). Try again; if it keeps happening, send a bug report."
        else -> "Google Drive sign-in for $email didn't finish, and Google gave no reason. Try again; if it keeps happening, send a bug report."
    }
}
