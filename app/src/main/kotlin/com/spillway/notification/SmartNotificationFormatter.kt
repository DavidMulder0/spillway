package com.spillway.notification

import java.util.Locale

/**
 * Formats notification titles for the "Smart display notifications" behavior toggle.
 *
 * Currently simplifies standalone email address titles by dropping meaningless local parts
 * (e.g. `no-reply@`), routing subdomains (e.g. `mail.`), free/personal email domains
 * (e.g. `@gmail.com`), and generic TLDs (`.com`, `.org`, `.net`) when showing a bare domain.
 */
object SmartNotificationFormatter {

    private val EMAIL_REGEX = Regex(
        "^[A-Za-z0-9._%+-]+@([A-Za-z0-9-]+(?:\\.[A-Za-z0-9-]+)+)$"
    )

    private val LOCAL_PART_SEPARATOR_REGEX = Regex("[._-]+")

    /** Automated, generic, or role-based local parts that carry no sender identity. */
    val MEANINGLESS_LOCAL_PARTS: Set<String> = setOf(
        "abuse",
        "account",
        "accounts",
        "admin",
        "administrator",
        "alert",
        "alerts",
        "auth",
        "auto",
        "automated",
        "billing",
        "bot",
        "bounce",
        "bounces",
        "careers",
        "confirm",
        "confirmation",
        "contact",
        "daemon",
        "delivery",
        "digest",
        "do-not-reply",
        "do_not_reply",
        "donotreply",
        "email",
        "feedback",
        "hello",
        "help",
        "hi",
        "hostmaster",
        "hr",
        "inbox",
        "info",
        "invoice",
        "invoices",
        "jobs",
        "legal",
        "mail",
        "mailer",
        "mailer-daemon",
        "marketing",
        "media",
        "message",
        "messages",
        "news",
        "newsletter",
        "no-reply",
        "no_reply",
        "noreply",
        "notification",
        "notifications",
        "notify",
        "office",
        "order",
        "orders",
        "postmaster",
        "press",
        "privacy",
        "receipt",
        "receipts",
        "reply",
        "robot",
        "sales",
        "security",
        "service",
        "services",
        "shipping",
        "spam",
        "support",
        "system",
        "team",
        "tracking",
        "update",
        "updates",
        "verification",
        "verify",
        "webmaster",
        "welcome"
    )

    /** Free or personal email provider domains where the local part identifies the sender. */
    val MEANINGLESS_DOMAINS: Set<String> = setOf(
        // Google
        "gmail.com",
        "googlemail.com",
        // Microsoft
        "hotmail.com",
        "hotmail.co.uk",
        "hotmail.de",
        "hotmail.es",
        "hotmail.fr",
        "hotmail.it",
        "live.com",
        "live.co.uk",
        "msn.com",
        "outlook.com",
        "outlook.co.uk",
        // Yahoo
        "rocketmail.com",
        "yahoo.ca",
        "yahoo.co.jp",
        "yahoo.co.uk",
        "yahoo.com",
        "yahoo.de",
        "yahoo.es",
        "yahoo.fr",
        "yahoo.it",
        "ymail.com",
        // Apple
        "icloud.com",
        "mac.com",
        "me.com",
        // Proton & privacy providers
        "duck.com",
        "fastmail.com",
        "fastmail.fm",
        "hey.com",
        "pm.me",
        "proton.me",
        "protonmail.ch",
        "protonmail.com",
        "tuta.com",
        "tuta.io",
        "tutanota.com",
        // Global webmail / ISPs
        "126.com",
        "163.com",
        "aim.com",
        "aol.com",
        "atlas.cz",
        "att.net",
        "bellsouth.net",
        "btinternet.com",
        "centrum.cz",
        "charter.net",
        "comcast.net",
        "cox.net",
        "daum.net",
        "earthlink.net",
        "email.com",
        "email.cz",
        "free.fr",
        "freenet.de",
        "gmx.at",
        "gmx.ch",
        "gmx.com",
        "gmx.de",
        "gmx.net",
        "inbox.com",
        "interia.pl",
        "laposte.net",
        "libero.it",
        "mail.com",
        "mail.ru",
        "naver.com",
        "o2.pl",
        "onet.pl",
        "orange.fr",
        "post.cz",
        "qq.com",
        "rediffmail.com",
        "sbcglobal.net",
        "seznam.cz",
        "sky.com",
        "t-online.de",
        "verizon.net",
        "virginmedia.com",
        "virgilio.it",
        "volny.cz",
        "wanadoo.fr",
        "web.de",
        "wp.pl",
        "yandex.com",
        "yandex.ru",
        "zoho.com",
        "zohomail.com"
    )

    /** Leading mail-routing subdomains stripped when displaying a sender domain. */
    private val MEANINGLESS_SUBDOMAINS: Set<String> = setOf(
        "alert",
        "alerts",
        "automated",
        "bounce",
        "bounces",
        "comms",
        "e",
        "em",
        "email",
        "emails",
        "inbound",
        "m",
        "mail",
        "mailer",
        "mg",
        "msg",
        "msgs",
        "newsletter",
        "newsletters",
        "no-reply",
        "noreply",
        "notification",
        "notifications",
        "notify",
        "outbound",
        "relay",
        "send",
        "sender",
        "smtp",
        "transactional",
        "update",
        "updates"
    )

    /** Generic TLDs dropped when presenting a bare second-level domain (e.g. `example.com` -> `example`). */
    private val DROPPABLE_TLDS: Set<String> = setOf(
        "com",
        "org",
        "net"
    )

    fun formatTitle(title: String): String {
        val trimmed = title.trim()
        if (trimmed.isEmpty() || '@' !in trimmed || ' ' in trimmed) return title

        val match = EMAIL_REGEX.matchEntire(trimmed) ?: return title
        val atIndex = trimmed.indexOf('@')
        val rawLocal = trimmed.substring(0, atIndex)
        val domainLower = match.groupValues[1].lowercase(Locale.ROOT)

        val localLower = rawLocal.lowercase(Locale.ROOT)
        val localBase = localLower.substringBefore('+')

        val dropLocal = localLower in MEANINGLESS_LOCAL_PARTS || localBase in MEANINGLESS_LOCAL_PARTS
        val dropDomain = domainLower in MEANINGLESS_DOMAINS

        return when {
            dropLocal && !dropDomain -> formatDomain(domainLower)
            !dropLocal && dropDomain -> formatLocalPart(rawLocal.substringBefore('+'))
            else -> title
        }
    }

    private fun formatLocalPart(rawLocal: String): String {
        val parts = rawLocal
            .split(LOCAL_PART_SEPARATOR_REGEX)
            .filter { it.isNotEmpty() }
        if (parts.isEmpty()) return rawLocal
        return parts.joinToString(" ") { part ->
            part.lowercase(Locale.ROOT).replaceFirstChar { ch ->
                if (ch.isLowerCase()) ch.titlecase(Locale.ROOT) else ch.toString()
            }
        }
    }

    private fun formatDomain(domainLower: String): String {
        val labels = domainLower.split('.').toMutableList()
        while (labels.size > 2 && labels.first() in MEANINGLESS_SUBDOMAINS) {
            labels.removeAt(0)
        }
        if (labels.size == 2 && labels.last() in DROPPABLE_TLDS) {
            return labels.first()
        }
        return labels.joinToString(".")
    }
}
