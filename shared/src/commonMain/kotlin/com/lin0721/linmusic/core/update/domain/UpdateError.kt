package com.lin0721.linmusic.core.update.domain

// 检查更新失败的分类，便于各端给出网络异常、限流等明确提示
sealed class UpdateError(message: String? = null, cause: Throwable? = null) : Exception(message, cause) {
    class RateLimited : UpdateError("GitHub API rate limit exceeded")
    class Network(cause: Throwable? = null) : UpdateError(cause?.message, cause)
    class Http(val code: Int) : UpdateError("HTTP $code")
    class InvalidResponse(cause: Throwable? = null) : UpdateError(cause?.message, cause)
}
