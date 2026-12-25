package app.hermesglasses

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import android.telecom.TelecomManager
import android.telephony.SmsManager

data class Person(val name: String, val number: String)

/** The phone's contacts, calls and texts. Nothing here runs until the user has said yes to the exact person and words. */
class Phonebook(private val context: Context) {
    private fun allowed(p: String) = context.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
    val canCall get() = allowed(Manifest.permission.CALL_PHONE) && allowed(Manifest.permission.READ_CONTACTS)
    val canText get() = allowed(Manifest.permission.SEND_SMS) && allowed(Manifest.permission.READ_CONTACTS)

    /** People matching a spoken name, best first, one entry each. */
    fun find(spoken: String): List<Person> {
        val all = mutableListOf<Person>()
        context.contentResolver.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER), null, null,
            ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY + " DESC")?.use { c ->
            while (c.moveToNext()) all += Person(c.getString(0) ?: continue, c.getString(1) ?: continue)
        }
        // A name heard in Kannada or Hindi letters is usually saved in English ones.
        val names = if (spoken.any { it in '\u0900'..'\u0DFF' }) listOf(spoken) + forms(latin(spoken)) else forms(spoken)
        return names.firstNotNullOfOrNull { match(it, all).ifEmpty { null } }
            // And the other way round: a contact saved in Kannada letters, asked for in English ones.
            ?: all.filter { it.name.any { c -> c in '\u0900'..'\u0DFF' } }.associateBy { latin(it.name) }.let { by -> names.firstNotNullOfOrNull { n -> match(n, by.keys.map { Person(it, "") }).ifEmpty { null } }.orEmpty().mapNotNull { by[it.name] } }
    }

    private fun latin(name: String): String = runCatching { android.icu.text.Transliterator.getInstance("Any-Latin; Latin-ASCII; Lower").transliterate(name) }.getOrDefault(name)

    @SuppressLint("MissingPermission") // checked by the caller with canCall
    fun call(number: String) {
        context.getSystemService(TelecomManager::class.java).placeCall(Uri.fromParts("tel", number, null), null)
    }

    fun text(number: String, words: String) {
        val sms = context.getSystemService(SmsManager::class.java)
        val parts = sms.divideMessage(words)
        if (parts.size > 1) sms.sendMultipartTextMessage(number, null, parts, null, null) else sms.sendTextMessage(number, null, words, null, null)
    }

    /** Leaves a page to finish on the phone: paying and confirming a booking stay with the user. */
    fun leaveLink(title: String, url: String) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(LINKS, "Things to finish on your phone", NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(context, url.hashCode(), Intent(Intent.ACTION_VIEW, Uri.parse(url)), PendingIntent.FLAG_IMMUTABLE)
        nm.notify(20_000 + (url.hashCode() and 0xFFF), Notification.Builder(context, LINKS).setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title).setContentText(Uri.parse(url).host).setContentIntent(open).setAutoCancel(true)
            .setLocalOnly((context.applicationContext as GlassesApp).desk.linked.value).build())
    }

    companion object {
        private const val LINKS = "links"
        private val EMERGENCY = setOf("000", "112", "911", "999", "100", "101", "102", "108", "106")

        fun isEmergency(who: String) = who.filter { it.isDigit() } in EMERGENCY ||
            Regex("\\b(?:ambulance|police|fire brigade|fire department|emergency|triple zero|triple o)\\b|ಆಂಬುಲೆನ್ಸ್|ಆಂಬ್ಯುಲೆನ್ಸ್|ಅಂಬುಲೆನ್ಸ್|ಪೊಲೀಸ್|ಪೋಲೀಸ್|ಪೊಲೀಸ|एम्बुलेंस|एंबुलेंस|पुलिस").containsMatchIn(who.lowercase())

        /** Kannada puts endings on names: "ammange" and "kiranige" are to Amma and to Kiran. The name as heard comes first. */
        fun forms(name: String): List<String> = (listOf(name) + listOf("ni", "vi", "n", "i").filter { name.endsWith(it) && name.length > it.length + 2 }.map { name.removeSuffix(it) }).distinct()

        /** Roughly how a name sounds, because "Raahul" and "Rahul" or "Lakshmi" and "Laxmi" are the same person. */
        fun sound(name: String): String {
            var s = name.lowercase().replace(Regex("[^a-z]"), "").replace("x", "ks")
            for ((a, b) in listOf("aa" to "a", "ee" to "i", "ii" to "i", "oo" to "u", "uu" to "u", "ou" to "u", "ph" to "f", "th" to "t", "dh" to "d", "kh" to "k", "gh" to "g", "bh" to "b",
                "jh" to "j", "sh" to "s", "ch" to "c", "ck" to "k", "w" to "v", "z" to "j", "q" to "k", "y" to "i")) s = s.replace(a, b)
            s = s.replace(Regex("(.)\\1+"), "$1")
            return if (s.length > 3) s.removeSuffix("a") else s
        }

        fun match(spoken: String, all: List<Person>): List<Person> {
            fun plain(s: String) = s.lowercase().replace(Regex("[^\\p{L}\\p{M}\\p{N} ]"), "").trim()
            val want = plain(spoken).removePrefix("the ").removePrefix("my ")
            if (want.isEmpty()) return emptyList()
            val alike = sound(want).takeIf { it.length >= 3 }
            fun score(p: Person): Int {
                val n = plain(p.name)
                return when {
                    n == want -> 4
                    n.split(" ").first() == want -> 3
                    want.split(" ").all { w -> n.split(" ").any { it == w } } -> 3
                    want.length >= 4 && n.contains(want) -> 2
                    alike != null && (sound(n) == alike || sound(n.split(" ").first()) == alike) -> 1
                    else -> 0
                }
            }
            val scored = all.map { it to score(it) }.filter { it.second > 0 }
            val best = scored.maxOfOrNull { it.second } ?: return emptyList()
            return scored.filter { it.second == best }.map { it.first }.distinctBy { it.name }
        }
    }
}
