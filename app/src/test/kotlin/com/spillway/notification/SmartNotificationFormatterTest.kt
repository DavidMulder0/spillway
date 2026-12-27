package com.spillway.notification

import org.junit.Assert.assertEquals
import org.junit.Test

class SmartNotificationFormatterTest {

    @Test
    fun `matches requested email simplification examples`() {
        assertEquals("David", SmartNotificationFormatter.formatTitle("david@gmail.com"))
        assertEquals("novinky.deeplove.cz", SmartNotificationFormatter.formatTitle("info@novinky.deeplove.cz"))
        assertEquals("example", SmartNotificationFormatter.formatTitle("no-reply@example.com"))
        assertEquals("gitlab", SmartNotificationFormatter.formatTitle("no-reply@mail.gitlab.com"))
    }

    @Test
    fun `drops free email domains and formats local part`() {
        assertEquals("John Doe", SmartNotificationFormatter.formatTitle("john.doe@hotmail.com"))
        assertEquals("Jane Smith", SmartNotificationFormatter.formatTitle("jane_smith@live.com"))
        assertEquals("Alice", SmartNotificationFormatter.formatTitle("alice+news@proton.me"))
        assertEquals("Bob", SmartNotificationFormatter.formatTitle("BOB@icloud.com"))
        assertEquals("Petr", SmartNotificationFormatter.formatTitle("petr@seznam.cz"))
    }

    @Test
    fun `drops blacklisted local parts and routing subdomains`() {
        assertEquals("github", SmartNotificationFormatter.formatTitle("notifications@github.com"))
        assertEquals("stripe", SmartNotificationFormatter.formatTitle("noreply+receipt@mg.stripe.com"))
        assertEquals("mozilla", SmartNotificationFormatter.formatTitle("support@mozilla.org"))
        assertEquals("cloudflare", SmartNotificationFormatter.formatTitle("alerts@notify.mail.cloudflare.net"))
        assertEquals("novinky.deeplove.cz", SmartNotificationFormatter.formatTitle("info@mail.novinky.deeplove.cz"))
    }

    @Test
    fun `keeps email untouched when both parts are meaningful or both are meaningless`() {
        assertEquals("david@acme.com", SmartNotificationFormatter.formatTitle("david@acme.com"))
        assertEquals("no-reply@gmail.com", SmartNotificationFormatter.formatTitle("no-reply@gmail.com"))
        assertEquals("info@outlook.com", SmartNotificationFormatter.formatTitle("info@outlook.com"))
    }

    @Test
    fun `leaves non-email titles untouched`() {
        assertEquals("Alice", SmartNotificationFormatter.formatTitle("Alice"))
        assertEquals("Design Team · Bob", SmartNotificationFormatter.formatTitle("Design Team · Bob"))
        assertEquals("Meeting @ 3pm", SmartNotificationFormatter.formatTitle("Meeting @ 3pm"))
        assertEquals("Email from david@gmail.com", SmartNotificationFormatter.formatTitle("Email from david@gmail.com"))
        assertEquals("", SmartNotificationFormatter.formatTitle(""))
    }

    @Test
    fun `preserves non-droppable TLDs and meaningful subdomains`() {
        assertEquals("example.io", SmartNotificationFormatter.formatTitle("noreply@example.io"))
        assertEquals("shop.example.com", SmartNotificationFormatter.formatTitle("orders@shop.example.com"))
    }
}
