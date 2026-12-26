package app.hermesglasses

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Person
import android.app.RemoteInput
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon

/** Test builds only: a WhatsApp in miniature. It posts messages the way WhatsApp does, with its Reply button, and says what arrives there. See tools/e2e/taps.py. */
class TestChat : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val chat = intent.getStringExtra("chat") ?: return
        val nm = context.getSystemService(NotificationManager::class.java)
        RemoteInput.getResultsFromIntent(intent)?.getCharSequence("reply")?.let { Diag.log("pretend whatsapp got: \"$it\" for $chat"); all[chat]?.add(Triple("", it.toString(), System.currentTimeMillis())); return post(context, nm, chat) }
        if (intent.getBooleanExtra("gone", false)) { nm.cancel(chat, 7); all.remove(chat); return }
        all.getOrPut(chat) { mutableListOf() }.add(Triple(intent.getStringExtra("who") ?: chat, intent.getStringExtra("text").orEmpty(), System.currentTimeMillis()))
        post(context, nm, chat)
    }

    private fun post(context: Context, nm: NotificationManager, chat: String) {
        nm.createNotificationChannel(NotificationChannel("pretend-whatsapp", "Pretend WhatsApp", NotificationManager.IMPORTANCE_DEFAULT))
        val said = all[chat].orEmpty()
        val group = said.any { it.first.isNotEmpty() && it.first != chat }
        val style = Notification.MessagingStyle(Person.Builder().setName("You").build()).setGroupConversation(group)
        if (group) style.conversationTitle = "$chat (${said.size} messages)"
        said.forEach { (who, text, at) -> style.addMessage(text, at, if (who.isEmpty()) null else Person.Builder().setName(who).build()) }
        val answer = PendingIntent.getBroadcast(context, chat.hashCode(), Intent(context, TestChat::class.java).putExtra("chat", chat), PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        nm.notify(chat, 7, Notification.Builder(context, "pretend-whatsapp").setSmallIcon(R.drawable.ic_notification).setStyle(style)
            .addAction(Notification.Action.Builder(null as Icon?, "Reply", answer).addRemoteInput(RemoteInput.Builder("reply").setLabel("Reply").build()).build()).build())
    }

    private companion object { val all = HashMap<String, MutableList<Triple<String, String, Long>>>() }
}
