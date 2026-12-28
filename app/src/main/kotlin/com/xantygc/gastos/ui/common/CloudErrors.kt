package com.xantygc.gastos.ui.common

import androidx.annotation.StringRes
import com.xantygc.gastos.R
import com.xantygc.gastos.domain.CloudError

@get:StringRes
val CloudError.message: Int
    get() = when (this) {
        CloudError.OFFLINE -> R.string.cloud_offline
        CloudError.WRONG_CREDENTIALS -> R.string.cloud_wrong_credentials
        CloudError.INVALID_EMAIL -> R.string.cloud_invalid_email
        CloudError.EMAIL_IN_USE -> R.string.cloud_email_in_use
        CloudError.WEAK_PASSWORD -> R.string.cloud_weak_password
        CloudError.GOOGLE_FAILED -> R.string.cloud_google_failed
        CloudError.GOOGLE_DISMISSED -> R.string.cloud_google_dismissed
        CloudError.TOO_MANY_REQUESTS -> R.string.cloud_too_many_requests
        CloudError.INVITATION_NOT_FOUND -> R.string.cloud_invitation_not_found
        CloudError.INVITATION_EXPIRED -> R.string.cloud_invitation_expired
        CloudError.ALREADY_MEMBER -> R.string.cloud_already_member
        CloudError.NOT_ALLOWED -> R.string.cloud_not_allowed
        CloudError.NEEDS_RECENT_LOGIN -> R.string.cloud_needs_recent_login
        CloudError.UNKNOWN -> R.string.cloud_unknown
    }
