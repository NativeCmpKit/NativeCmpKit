@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.apdelrahman1911.nativecmpkit.permissions

import platform.Contacts.CNLabeledValue
import platform.Contacts.CNMutableContact
import platform.Contacts.CNPhoneNumber
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class IosContactFieldsTest {
    @Test fun usesTheReturnedContactWithoutAnAddressBookLookup() {
        val contact = CNMutableContact().apply {
            setGivenName("Example")
            val phone = requireNotNull(CNPhoneNumber.phoneNumberWithStringValue("5550100"))
            setPhoneNumbers(listOf(CNLabeledValue.labeledValueWithLabel(null, phone)))
        }
        val picked = contact.toPickedContact()
        assertEquals(contact.identifier, picked.id)
        assertEquals("Example", picked.displayName)
        assertEquals(listOf("5550100"), picked.phoneNumbers)
        assertTrue(picked.emails.isEmpty())
    }
}
