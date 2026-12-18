package app.stepunlock

import android.content.Context
import java.time.LocalDate

/**
 * Daily balance (resets at local midnight). 100 steps = 1 minute, stored up to 60 minutes
 * (steps beyond a full balance are wasted). The timer only counts down while it is running;
 * when it is stopped, blocked apps and sites are blocked.
 */
object Wallet {
    private fun sp(c: Context) = c.applicationContext.getSharedPreferences("wallet", Context.MODE_PRIVATE)

    @Synchronized
    private fun rollDay(c: Context) {
        val today = LocalDate.now().toString()
        if (sp(c).getString("day", "") != today) {
            sp(c).edit().putString("day", today).putInt("steps", 0).putInt("credited", 0)
                .putInt("balance", 0).putBoolean("running", false).apply()
        }
    }

    @Synchronized fun steps(c: Context): Int { rollDay(c); return sp(c).getInt("steps", 0) }
    @Synchronized fun balanceSec(c: Context): Int { rollDay(c); return sp(c).getInt("balance", 0) }

    /** Updates today's step count and credits every newly completed 100 steps. */
    @Synchronized
    fun setSteps(c: Context, steps: Int) {
        rollDay(c)
        val s = maxOf(steps, sp(c).getInt("steps", 0)) // steps only go up within a day
        val blocks = s / Config.STEPS_PER_BLOCK
        val add = blocks - sp(c).getInt("credited", 0)
        val e = sp(c).edit().putInt("steps", s)
        if (add > 0) {
            val b = minOf(Config.MAX_BALANCE_SECONDS, balanceSec(c) + add * Config.SECONDS_PER_BLOCK)
            e.putInt("balance", b).putInt("credited", blocks)
        }
        e.apply()
    }

    @Synchronized fun isRunning(c: Context): Boolean { rollDay(c); return sp(c).getBoolean("running", false) && balanceSec(c) > 0 }
    fun canScroll(c: Context) = isRunning(c)
    fun isFull(c: Context) = balanceSec(c) >= Config.MAX_BALANCE_SECONDS

    @Synchronized
    fun start(c: Context): Boolean {
        if (balanceSec(c) <= 0) return false
        sp(c).edit().putBoolean("running", true).apply()
        return true
    }

    @Synchronized fun stop(c: Context) { sp(c).edit().putBoolean("running", false).apply() }

    /** Counts down [sec] seconds; the timer stops by itself at 0. Returns the remaining balance. */
    @Synchronized
    fun consume(c: Context, sec: Int): Int {
        val b = maxOf(0, balanceSec(c) - sec)
        val e = sp(c).edit().putInt("balance", b)
        if (b == 0) e.putBoolean("running", false)
        e.apply()
        return b
    }

    fun stepsToNext(c: Context): Int = Config.STEPS_PER_BLOCK - steps(c) % Config.STEPS_PER_BLOCK
}
