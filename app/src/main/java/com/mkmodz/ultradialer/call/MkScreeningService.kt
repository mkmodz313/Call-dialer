package com.mkmodz.ultradialer.call

import android.Manifest
import android.os.Build
import android.telecom.Call
import android.telecom.CallScreeningService
import com.mkmodz.ultradialer.data.ContactsRepo
import com.mkmodz.ultradialer.data.Store
import com.mkmodz.ultradialer.util.hasPerm

/** Real call blocking: rejects calls from blocked numbers (and optionally unknown callers). */
class MkScreeningService : CallScreeningService() {
    override fun onScreenCall(callDetails: Call.Details) {
        Store.init(this)
        val incoming = Build.VERSION.SDK_INT < 29 ||
            callDetails.callDirection == Call.Details.DIRECTION_INCOMING
        if (!incoming) {
            respondToCall(callDetails, CallResponse.Builder().build())
            return
        }
        val number = callDetails.handle?.schemeSpecificPart ?: ""
        var block = Store.isBlocked(number)
        if (!block && Store.blockUnknown.value && hasPerm(this, Manifest.permission.READ_CONTACTS)) {
            block = number.isEmpty() || !ContactsRepo.isKnown(this, number)
        }
        val response = CallResponse.Builder()
            .setDisallowCall(block)
            .setRejectCall(block)
            .setSkipNotification(block)
            .build()
        respondToCall(callDetails, response)
    }
}
