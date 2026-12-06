package com.alp.alpha.domain

enum class PauseMode { NORMAL, MARGIN_CALL, AFTER_HOURS }

object Friction {

    /** After-hours wins over margin call; margin call = at or over budget. */
    fun mode(spentMin: Int, budget: Int, afterHours: Boolean): PauseMode = when {
        afterHours -> PauseMode.AFTER_HOURS
        spentMin >= budget -> PauseMode.MARGIN_CALL
        else -> PauseMode.NORMAL
    }

    /** Normal pause uses the user's setting (default 5 s); margin call ≥ 15 s; after-hours ≥ 20 s. */
    fun countdownSeconds(mode: PauseMode, baseSeconds: Int): Int {
        val base = baseSeconds.coerceIn(1, 60)
        return when (mode) {
            PauseMode.NORMAL -> base
            PauseMode.MARGIN_CALL -> maxOf(base, 15)
            PauseMode.AFTER_HOURS -> maxOf(base, 20)
        }
    }
}

/** Time-limited "Open anyway" passes per app. In-memory; a pass simply ends if the process dies. */
class PassBook(private val clock: () -> Long) {
    private val passes = HashMap<String, Long>()

    @Synchronized
    fun grant(packageName: String, minutes: Int): Long {
        val expiry = clock() + minutes.coerceAtLeast(1) * 60_000L
        passes[packageName] = expiry
        return expiry
    }

    @Synchronized
    fun isActive(packageName: String): Boolean {
        val expiry = passes[packageName] ?: return false
        if (clock() >= expiry) {
            passes.remove(packageName)
            return false
        }
        return true
    }

    @Synchronized
    fun expiresAt(packageName: String): Long? = passes[packageName]?.takeIf { it > clock() }

    @Synchronized
    fun clear() = passes.clear()
}

/**
 * Decides whether a window change should bring up the pause screen. Guarantees against loops:
 * never-block packages (Alpha, launchers, dialer, system UI, keyboards, settings) are ignored,
 * an active pass lets the app through, and the same app can't re-trigger within [debounceMs]
 * (dialogs inside the app, the transition back after "Close app", etc.).
 */
class Gatekeeper(private val clock: () -> Long, private val debounceMs: Long = 2_000L) {
    private var lastPackage: String? = null
    private var lastAt = Long.MIN_VALUE / 2

    @Synchronized
    fun shouldPause(packageName: String, appClass: AppClass, neverBlock: Set<String>, passActive: Boolean): Boolean {
        if (packageName in neverBlock) return false
        if (appClass != AppClass.SPENDING) return false
        if (passActive) return false
        val now = clock()
        if (packageName == lastPackage && now - lastAt < debounceMs) return false
        lastPackage = packageName
        lastAt = now
        return true
    }

    /** Call when the pause screen closes, so the app's last frames while leaving can't re-trigger it. */
    @Synchronized
    fun touch(packageName: String) {
        lastPackage = packageName
        lastAt = clock()
    }
}

/** Original lines in the spirit of identity-based habits (written for Alpha, not quoted from any book). */
object HabitLines {
    val LINES = listOf(
        "You're the kind of person who closes the app first.",
        "The feed will still be there. Your focus might not.",
        "Small deposits, every day. That's the whole strategy.",
        "Your attention is capital. Allocate it like an investor.",
        "Be the investor, not the product.",
        "This is a choice, not a reflex. Make it on purpose.",
        "Boredom is the price of compounding. Pay it gladly.",
        "Who you're becoming doesn't need this right now.",
        "Every closed app is a quiet win only you will see.",
        "Discipline tonight is calm on exam day.",
        "You set the benchmark. Now beat it.",
        "Short the scroll. Go long on yourself.",
        "One less open. One more page.",
        "A calm mind outperforms a busy feed.",
        "The market rewards patience. So does your transcript.",
        "Notice the urge. Let it pass like a candle closing.",
        "Your future self is the shareholder. Act like it.",
        "Protect the morning by closing the night.",
        "Consistency beats intensity, in the gym and on the phone.",
        "You've done hard things today. This one is easy.",
        "Moments like this are where identity gets built.",
        "Ask honestly: is this investing or spending?",
        "Tiny edges, compounded, become unfair advantages.",
        "Sometimes the best trade is no trade.",
        "Sleep is the highest-yield asset you own.",
        "Readers read. Lifters lift. Which one are you right now?",
        "Your streak is a promise you made to yourself. Keep it.",
        "Attention spent here is attention not spent on what matters.",
        "Close it now and the rest of the evening is yours.",
        "Be someone whose phone works for them.",
        "Strong people put things down too.",
        "Ten quiet minutes now buy a sharper mind tomorrow.",
    )

    fun pick(seed: Long): String = LINES[Math.floorMod(seed, LINES.size.toLong()).toInt()]
}
