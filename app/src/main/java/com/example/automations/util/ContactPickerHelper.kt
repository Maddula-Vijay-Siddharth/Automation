package com.example.automations.util

import android.content.Context
import android.net.Uri
import android.provider.ContactsContract
import android.util.Log

object ContactPickerHelper {

    private const val TAG = "ContactPickerHelper"

    /**
     * Resolves contact display name and primary phone number from a picked contact URI.
     * Supports both ContactsContract.Contacts URIs and ContactsContract.CommonDataKinds.Phone URIs.
     */
    fun resolveContactDetails(context: Context, contactUri: Uri): Pair<String?, String?> {
        var name: String? = null
        var number: String? = null

        try {
            // Step 1: Check if the URI directly points to a Phone data row (e.g. from CommonDataKinds.Phone.CONTENT_URI pick)
            val phoneProjection = arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER,
                ContactsContract.CommonDataKinds.Phone.CONTACT_ID
            )

            var contactId: String? = null

            try {
                val directCursor = context.contentResolver.query(contactUri, phoneProjection, null, null, null)
                directCursor?.use { c ->
                    if (c.moveToFirst()) {
                        val nameIdx = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                        val numIdx = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                        val idIdx = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)

                        if (nameIdx != -1) name = c.getString(nameIdx)
                        if (numIdx != -1) number = c.getString(numIdx)
                        if (idIdx != -1) contactId = c.getString(idIdx)
                    }
                }
            } catch (e: Exception) {
                Log.d(TAG, "Direct Phone query on $contactUri not supported: ${e.message}")
            }

            // If we obtained a valid phone number directly from the picked item, return right away
            if (!number.isNullOrBlank()) {
                val cleanNumber = number?.replace(Regex("[^0-9+*#]"), "")?.trim()
                return Pair(name?.trim(), if (!cleanNumber.isNullOrBlank()) cleanNumber else number?.trim())
            }

            // Step 2: Query URI as a contact entity (ContactsContract.Contacts)
            val contactProjection = arrayOf(
                ContactsContract.Contacts._ID,
                ContactsContract.Contacts.DISPLAY_NAME,
                ContactsContract.Contacts.HAS_PHONE_NUMBER
            )

            var hasPhone = true
            try {
                val contactCursor = context.contentResolver.query(contactUri, contactProjection, null, null, null)
                contactCursor?.use { c ->
                    if (c.moveToFirst()) {
                        val idIdx = c.getColumnIndex(ContactsContract.Contacts._ID)
                        val nameIdx = c.getColumnIndex(ContactsContract.Contacts.DISPLAY_NAME)
                        val hasPhoneIdx = c.getColumnIndex(ContactsContract.Contacts.HAS_PHONE_NUMBER)

                        if (idIdx != -1) contactId = c.getString(idIdx)
                        if (nameIdx != -1 && name.isNullOrBlank()) name = c.getString(nameIdx)
                        if (hasPhoneIdx != -1) hasPhone = c.getInt(hasPhoneIdx) > 0
                    }
                }
            } catch (e: Exception) {
                Log.d(TAG, "Contact query on $contactUri failed: ${e.message}")
            }

            // Step 3: Query phone numbers for contactId if available
            val idToQuery = contactId ?: contactUri.lastPathSegment
            if (idToQuery != null && hasPhone) {
                // Try 3a: Query via CommonDataKinds.Phone.CONTENT_URI with CONTACT_ID
                try {
                    val phonesCursor = context.contentResolver.query(
                        ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                        arrayOf(
                            ContactsContract.CommonDataKinds.Phone.NUMBER,
                            ContactsContract.CommonDataKinds.Phone.IS_PRIMARY,
                            ContactsContract.CommonDataKinds.Phone.TYPE
                        ),
                        "${ContactsContract.CommonDataKinds.Phone.CONTACT_ID} = ?",
                        arrayOf(idToQuery),
                        "${ContactsContract.CommonDataKinds.Phone.IS_PRIMARY} DESC"
                    )

                    phonesCursor?.use { pc ->
                        if (pc.moveToFirst()) {
                            val numIdx = pc.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                            if (numIdx != -1) {
                                number = pc.getString(numIdx)
                            }
                        }
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Querying Phone.CONTENT_URI for id $idToQuery: ${e.message}")
                }

                // Try 3b: If number is still null, query via Uri.withAppendedPath(contactUri, Contacts.Data.CONTENT_DIRECTORY)
                if (number.isNullOrBlank()) {
                    try {
                        val contactDataUri = Uri.withAppendedPath(contactUri, ContactsContract.Contacts.Data.CONTENT_DIRECTORY)
                        val dataCursor = context.contentResolver.query(
                            contactDataUri,
                            arrayOf(
                                ContactsContract.CommonDataKinds.Phone.NUMBER,
                                ContactsContract.CommonDataKinds.Phone.MIMETYPE
                            ),
                            "${ContactsContract.Data.MIMETYPE} = ?",
                            arrayOf(ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE),
                            null
                        )
                        dataCursor?.use { dc ->
                            if (dc.moveToFirst()) {
                                val numIdx = dc.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                                if (numIdx != -1) {
                                    number = dc.getString(numIdx)
                                }
                            }
                        }
                    } catch (e: Exception) {
                        Log.d(TAG, "Querying contact Data directory: ${e.message}")
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to resolve contact details from URI $contactUri: ${e.message}", e)
        }

        val cleanNumber = number?.replace(Regex("[^0-9+*#]"), "")?.trim()
        val finalNumber = if (!cleanNumber.isNullOrBlank()) cleanNumber else number?.trim()

        return Pair(name?.trim()?.ifBlank { null }, finalNumber?.ifBlank { null })
    }
}

