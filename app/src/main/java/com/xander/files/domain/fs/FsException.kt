package com.xander.files.domain.fs

import com.xander.files.L
import com.xander.files.R
import java.io.IOException

/** Typed failures surfaced to the UI with clear messages. */
sealed class FsException(message: String, cause: Throwable? = null) : IOException(message, cause) {
    class NotFound(val path: FsPath) : FsException(L.s(R.string.m_fs_not_found, path.name.ifEmpty { path.toString() }))
    class AlreadyExists(val path: FsPath) : FsException(L.s(R.string.m_fs_exists, path.name))
    class PermissionDenied(val path: FsPath?, cause: Throwable? = null) : FsException(path?.let { L.s(R.string.m_perm_denied_x, it.path) } ?: L.s(R.string.m_perm_denied), cause)
    class NetworkLost(cause: Throwable? = null) : FsException(L.s(R.string.m_net_lost), cause)
    class AuthRequired(val authority: String, cause: Throwable? = null) : FsException("Sign-in required or expired", cause)
    class OutOfSpace(cause: Throwable? = null) : FsException(L.s(R.string.m_no_space), cause)
    class PasswordRequired(val path: FsPath) : FsException(L.s(R.string.m_pw_required))
    class WrongPassword(cause: Throwable? = null) : FsException(L.s(R.string.m_wrong_pw), cause)
    class Unsupported(op: String) : FsException(L.s(R.string.m_not_supported, op))
    class NotADirectory(val path: FsPath) : FsException(L.s(R.string.m_not_folder, path.name))
    class InvalidName(name: String) : FsException(L.s(R.string.m_invalid_name_x, name))
    class Cancelled : FsException(L.s(R.string.m_cancelled))
    open class Generic(message: String, cause: Throwable? = null) : FsException(message, cause)

    val retryable: Boolean get() = this is NetworkLost

    companion object {
        /** Maps arbitrary platform/library exceptions to typed ones. */
        fun wrap(t: Throwable, path: FsPath? = null): FsException = when (t) {
            is FsException -> t
            is kotlinx.coroutines.CancellationException -> Cancelled()
            is SecurityException -> PermissionDenied(path, t)
            is javax.net.ssl.SSLHandshakeException -> Generic(
                if (generateSequence(t as Throwable) { it.cause }.any { it is java.security.cert.CertificateException })
                    L.s(R.string.m_cert_untrusted)
                else L.s(R.string.m_tls_failed, t.message), t)
            is java.net.SocketTimeoutException, is java.net.ConnectException, is java.net.UnknownHostException,
            is java.net.NoRouteToHostException, is java.net.SocketException, is javax.net.ssl.SSLException -> NetworkLost(t)
            is java.io.FileNotFoundException -> {
                val m = t.message.orEmpty()
                when {
                    m.contains("EACCES") || m.contains("Permission denied") -> PermissionDenied(path, t)
                    m.contains("ENOSPC") -> OutOfSpace(t)
                    path != null -> NotFound(path)
                    else -> Generic(m, t)
                }
            }
            else -> {
                val m = t.message.orEmpty()
                when {
                    m.contains("ENOSPC") || m.contains("No space left") -> OutOfSpace(t)
                    m.contains("EACCES") || m.contains("EPERM") || m.contains("Permission denied") -> PermissionDenied(path, t)
                    else -> Generic(m.ifBlank { t.javaClass.simpleName }, t)
                }
            }
        }
    }
}
