package com.aura.jarvis

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.BatteryManager
import android.provider.AlarmClock
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

sealed class CommandResult {
    data class Reply(val text: String) : CommandResult()
    data object NeedsAi : CommandResult()
}

object CommandEngine {

    fun handleLocal(context: Context, store: AssistantStore, rawInput: String): CommandResult {
        val input = rawInput.trim()
        val lower = input.lowercase(Locale.getDefault())
        val nameSuffix = store.userName.takeIf { it.isNotBlank() }?.let { ", $it" } ?: ""

        // Greetings
        if (lower in listOf("hi", "hello", "hey", "hey jarvis", "jarvis", "aura", "hey aura", "wake up")) {
            return CommandResult.Reply("Online and at your service$nameSuffix. What shall we tackle first?")
        }

        // Who are you
        if (lower.contains("who are you") || lower.contains("what is your name")) {
            return CommandResult.Reply("I'm AURA — your personal mobile AI assistant, built to keep your day running smoothly.")
        }

        // Time
        if (lower.contains("what time") || lower == "time" || lower.contains("current time")) {
            val formatted = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date())
            return CommandResult.Reply("It's $formatted right now.")
        }

        // Date
        if (lower.contains("what date") || lower.contains("what day") || lower == "date" || lower.contains("today's date")) {
            val formatted = SimpleDateFormat("EEEE, MMMM d, yyyy", Locale.getDefault()).format(Date())
            return CommandResult.Reply("Today is $formatted.")
        }

        // Battery
        if (lower.contains("battery")) {
            val bm = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
            val pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            val note = when {
                pct >= 80 -> "Plenty of charge."
                pct >= 30 -> "Holding steady."
                else -> "You may want a charger soon."
            }
            return CommandResult.Reply("Power is at $pct percent. $note")
        }

        // Remember a fact
        val rememberRegex = Regex("""^(?:please\s+)?remember(?:\s+that)?\s+(.+)$""", RegexOption.IGNORE_CASE)
        rememberRegex.find(input)?.let { match ->
            val fact = match.groupValues[1].trim()
            store.addMemory(fact)
            return CommandResult.Reply("Noted. I'll remember that: \"$fact\".")
        }

        // Recall memories
        if (lower.contains("what do you remember") || lower.contains("my memories") || lower.contains("what do you know about me")) {
            val mems = store.getMemories()
            return if (mems.isEmpty()) {
                CommandResult.Reply("My memory bank is empty so far. Tell me something like \"remember that I prefer morning meetings.\"")
            } else {
                val summary = mems.take(5).joinToString(separator = "\n• ", prefix = "Here's what I remember:\n• ")
                CommandResult.Reply(summary)
            }
        }

        // Forget matching fact
        val forgetRegex = Regex("""^forget(?:\s+about)?\s+(.+)$""", RegexOption.IGNORE_CASE)
        forgetRegex.find(input)?.let { match ->
            val query = match.groupValues[1].trim()
            val removed = store.forgetMatching(query)
            return if (removed > 0) {
                CommandResult.Reply("Removed $removed matching item${if (removed == 1) "" else "s"} from memory.")
            } else {
                CommandResult.Reply("I didn't find anything in memory matching \"$query\".")
            }
        }

        // Reminders
        val reminderRegex = Regex("""^(?:remind me to|add reminder|save reminder|note to self:?)\s+(.+)$""", RegexOption.IGNORE_CASE)
        reminderRegex.find(input)?.let { match ->
            val item = match.groupValues[1].trim()
            store.addReminder(item)
            return CommandResult.Reply("Reminder saved: \"$item\".")
        }

        if (lower.contains("my reminders") || lower.contains("show reminders") || lower.contains("list reminders")) {
            val rems = store.getReminders()
            return if (rems.isEmpty()) {
                CommandResult.Reply("You have no active reminders.")
            } else {
                val text = rems.take(6).joinToString(separator = "\n• ", prefix = "Your reminders:\n• ")
                CommandResult.Reply(text)
            }
        }

        // Timer
        val timerRegex = Regex("""(?:set|start)\s+(?:a\s+)?timer\s+(?:for\s+)?(\d+)\s*(second|seconds|sec|minute|minutes|min|hour|hours|hr)""", RegexOption.IGNORE_CASE)
        timerRegex.find(lower)?.let { match ->
            val amount = match.groupValues[1].toIntOrNull() ?: return@let
            val unit = match.groupValues[2]
            val seconds = when {
                unit.startsWith("h") -> amount * 3600
                unit.startsWith("m") -> amount * 60
                else -> amount
            }
            val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
                putExtra(AlarmClock.EXTRA_LENGTH, seconds)
                putExtra(AlarmClock.EXTRA_MESSAGE, "AURA Timer")
                putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return tryStart(context, intent, "Setting a timer for $amount $unit.")
        }

        // Alarm
        val alarmRegex = Regex("""(?:set|wake me)\s+(?:an?\s+)?(?:alarm\s+)?(?:for|at)\s+(\d{1,2})(?::(\d{2}))?\s*(am|pm)?""", RegexOption.IGNORE_CASE)
        alarmRegex.find(lower)?.let { match ->
            var hour = match.groupValues[1].toIntOrNull() ?: return@let
            val minute = match.groupValues[2].toIntOrNull() ?: 0
            val ampm = match.groupValues[3]
            if (ampm == "pm" && hour in 1..11) hour += 12
            if (ampm == "am" && hour == 12) hour = 0
            if (hour !in 0..23 || minute !in 0..59) return@let

            val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                putExtra(AlarmClock.EXTRA_HOUR, hour)
                putExtra(AlarmClock.EXTRA_MINUTES, minute)
                putExtra(AlarmClock.EXTRA_MESSAGE, "AURA Alarm")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val displayMin = minute.toString().padStart(2, '0')
            return tryStart(context, intent, "Opening alarm for $hour:$displayMin.")
        }

        // Dial phone number
        val callRegex = Regex("""^(?:call|dial)\s+([+\d\s\-()]{3,})$""", RegexOption.IGNORE_CASE)
        callRegex.find(input)?.let { match ->
            val number = match.groupValues[1].trim()
            val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return tryStart(context, intent, "Opening the dialer for $number.")
        }

        // Draft SMS
        val smsRegex = Regex("""^(?:text|sms|message)\s+([+\d\-()]+)(?:\s+saying|\s*[:,-])?\s*(.*)$""", RegexOption.IGNORE_CASE)
        smsRegex.find(input)?.let { match ->
            val number = match.groupValues[1].trim()
            val body = match.groupValues[2].trim()
            val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$number")).apply {
                putExtra("sms_body", body)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return tryStart(context, intent, "Drafting a message to $number.")
        }

        // Simple math
        val mathRegex = Regex("""^(?:what is|calculate|compute)?\s*(-?\d+(?:\.\d+)?)\s*([+\-*/xX×÷])\s*(-?\d+(?:\.\d+)?)\s*\??$""")
        mathRegex.find(input)?.let { match ->
            val a = match.groupValues[1].toDoubleOrNull() ?: return@let
            val op = match.groupValues[2]
            val b = match.groupValues[3].toDoubleOrNull() ?: return@let
            val res = when (op) {
                "+" -> a + b
                "-" -> a - b
                "*", "x", "X", "×" -> a * b
                "/", "÷" -> if (b != 0.0) a / b else return CommandResult.Reply("Division by zero is where I draw the line.")
                else -> return@let
            }
            val formatted = if (res % 1.0 == 0.0) res.toLong().toString() else String.format(Locale.getDefault(), "%.4f", res).trimEnd('0').trimEnd('.')
            return CommandResult.Reply("That's $formatted.")
        }

        // System status / joke
        if (lower.contains("status") || lower.contains("systems check")) {
            return CommandResult.Reply("All core systems nominal. ${store.getMemories().size} memories and ${store.getReminders().size} reminders active locally.")
        }

        if (lower.contains("help") || lower.contains("what can you do")) {
            return CommandResult.Reply(
                "Try saying:\n• \"What time is it?\" or \"Battery level\"\n• \"Set a timer for 5 minutes\"\n• \"Set alarm for 7:30 am\"\n• \"Remember that my Wi-Fi code is...\"\n• \"Remind me to buy coffee\"\n• \"Call 555-0199\"\nAdd an API key in Settings for full AI conversations."
            )
        }

        return CommandResult.NeedsAi
    }

    private fun tryStart(context: Context, intent: Intent, successMessage: String): CommandResult {
        return try {
            context.startActivity(intent)
            CommandResult.Reply(successMessage)
        } catch (_: Exception) {
            CommandResult.Reply("I couldn't open the app needed for that action on this device.")
        }
    }

    fun buildSystemPrompt(store: AssistantStore): String {
        val nameLine = store.userName.takeIf { it.isNotBlank() }?.let { "The user's name is $it." } ?: ""
        val memories = store.getMemories()
        val memBlock = if (memories.isNotEmpty()) {
            "Known facts about the user:\n" + memories.take(15).joinToString("\n") { "- $it" }
        } else {
            ""
        }
        return """
            You are AURA, a calm, sharp, quietly witty mobile AI assistant inspired by a refined British chief of staff.
            Keep responses concise (1 to 3 short sentences) and natural to read aloud—no markdown bullet lists or emojis unless necessary.
            $nameLine
            $memBlock
        """.trimIndent()
    }
}
