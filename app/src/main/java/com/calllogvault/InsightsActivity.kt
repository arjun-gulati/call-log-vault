package com.calllogvault

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * Insights (v1.4.3): a read only page over the saved calls.
 * Total talk time, most called people, missed call patterns,
 * busiest day and hour, and the monthly trend. Everything is
 * worked out on the phone from the vault alone, off the UI
 * thread, with flat cards and bars drawn natively. No schema
 * change, no network, no library.
 *
 * Privacy: the per person lists follow both v1.4.0 toggles
 * through VaultLogic.shouldShowPeopleInInsights. With either
 * toggle off, no name, count or talk time for a single person
 * appears here. Vault wide totals stay, the same line the
 * drawer stats already draw.
 */
class InsightsActivity : Activity() {

    private var dpF = 1f
    private fun dp(v: Int): Int = (v * dpF).toInt()
    private fun color(id: Int): Int = resources.getColor(id, theme)

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(UiKit.wrapContext(newBase))
    }

    // AMOLED black substitution, same pattern as MainActivity.
    private var wrappedRes: Resources? = null

    override fun getResources(): Resources {
        val base = super.getResources()
        if (!UiKit.isAmoled(this, base)) return base
        if (wrappedRes == null) wrappedRes = UiKit.wrapResources(this, base, null)
        return wrappedRes!!
    }

    private lateinit var body: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CrashLog.install(this)
        dpF = resources.displayMetrics.density
        buildShell()
        loadInsights()
    }

    private fun buildShell() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(color(R.color.bg))
            setPadding(dp(20), dp(14), dp(20), dp(8))
        }
        val back = TextView(this).apply {
            text = "‹  Back"
            textSize = 15f
            setTextColor(color(R.color.primary))
            setPadding(0, dp(4), dp(12), dp(10))
            isClickable = true
            pressFeedback()
            setOnClickListener { finish() }
        }
        root.addView(back)
        root.addView(TextView(this).apply {
            text = "Insights"
            textSize = 24f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(color(R.color.text))
        })
        root.addView(TextView(this).apply {
            text = "From your saved calls. Everything stays on this phone."
            textSize = 13f
            setTextColor(color(R.color.muted))
            setPadding(0, dp(4), 0, dp(14))
        })
        body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(TextView(this).apply {
            text = "Working out your insights..."
            textSize = 14f
            setTextColor(color(R.color.muted))
            setPadding(0, dp(24), 0, 0)
            gravity = Gravity.CENTER
        })
        val scroll = ScrollView(this)
        scroll.addView(body)
        root.addView(scroll, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
    }

    /**
     * Load and aggregate on the vault worker, so a large history
     * never freezes the page. Only finished numbers reach the UI.
     */
    private fun loadInsights() {
        val includePeople = VaultLogic.shouldShowPeopleInInsights(
            UiKit.showCallDetails(this), UiKit.showPeopleMenu(this)
        )
        VaultExecutor.service.execute {
            val insights = try {
                val helper = VaultDb.get(this)
                val records = helper.all(helper.readableDatabase)
                VaultLogic.computeInsights(records, includePeople)
            } catch (e: Exception) {
                null
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                render(insights, includePeople)
            }
        }
    }

    private fun render(insights: VaultLogic.Insights?, includePeople: Boolean) {
        body.removeAllViews()
        if (insights == null) {
            body.addView(emptyText("Insights could not be worked out. Go back and try again."))
            return
        }
        if (insights.totalCalls == 0) {
            body.addView(emptyText(
                "No calls saved yet.\nInsights will appear here once calls are saved."
            ))
            return
        }
        body.addView(overviewCard(insights))
        if (includePeople) {
            body.addView(peopleCard("MOST CALLED", insights.mostCalled, byTalk = false))
            body.addView(peopleCard("MOST TALK TIME", insights.topTalkPeople, byTalk = true))
        } else {
            body.addView(hiddenPeopleCard())
        }
        body.addView(busiestCard(insights))
        body.addView(missedCard(insights))
        body.addView(trendCard(insights))
        body.addView(TextView(this).apply {
            text = "Imagined by Arjun"
            textSize = 12f
            setTextColor(color(R.color.muted))
            gravity = Gravity.CENTER
            setPadding(0, dp(18), 0, dp(18))
        })
    }

    private fun emptyText(text: String): TextView = TextView(this).apply {
        this.text = text
        textSize = 14f
        setTextColor(color(R.color.muted))
        gravity = Gravity.CENTER
        setPadding(dp(16), dp(32), dp(16), 0)
    }

    private fun card(eyebrow: String): LinearLayout {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = dp(16).toFloat()
                setColor(color(R.color.card))
                setStroke(dp(1), color(R.color.border))
            }
            setPadding(dp(18), dp(16), dp(18), dp(16))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(14) }
        }
        card.addView(TextView(this).apply {
            text = eyebrow
            textSize = 11f
            setTypeface(typeface, Typeface.BOLD)
            letterSpacing = 0.18f
            setTextColor(color(R.color.eyebrow))
            setPadding(0, 0, 0, dp(10))
        })
        return card
    }

    private fun statRow(label: String, value: String): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(5), 0, dp(5))
        }
        row.addView(TextView(this).apply {
            text = label
            textSize = 14f
            setTextColor(color(R.color.muted))
            layoutParams = LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        row.addView(TextView(this).apply {
            text = value
            textSize = 14f
            typeface = UiKit.mediumTypeface
            setTextColor(color(R.color.text))
            gravity = Gravity.END
        })
        return row
    }

    /**
     * One labelled bar: label, flat track with a solid fill, and
     * the value. The fill share comes from plain layout weights,
     * so the bar is exact at any width with no measuring code.
     */
    private fun barRow(label: String, value: Int, max: Int, valueText: String, fillRes: Int): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(5), 0, dp(5))
        }
        row.addView(TextView(this).apply {
            text = label
            textSize = 13f
            setTextColor(color(R.color.text))
            layoutParams = LinearLayout.LayoutParams(dp(92), LinearLayout.LayoutParams.WRAP_CONTENT)
        })
        val track = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = GradientDrawable().apply {
                cornerRadius = dp(5).toFloat()
                setColor(color(R.color.input_fill))
            }
            layoutParams = LinearLayout.LayoutParams(
                0, dp(10), 1f
            ).apply { marginStart = dp(10); marginEnd = dp(10) }
        }
        val fraction = if (max > 0) value.toFloat() / max.toFloat() else 0f
        if (fraction > 0f) {
            track.addView(View(this).apply {
                background = GradientDrawable().apply {
                    cornerRadius = dp(5).toFloat()
                    setColor(color(fillRes))
                }
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, fraction))
        }
        if (fraction < 1f) {
            track.addView(View(this),
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f - fraction))
        }
        row.addView(track)
        row.addView(TextView(this).apply {
            text = valueText
            textSize = 13f
            typeface = UiKit.mediumTypeface
            setTextColor(color(R.color.text))
            gravity = Gravity.END
            minWidth = dp(44)
        })
        return row
    }

    private fun overviewCard(insights: VaultLogic.Insights): LinearLayout {
        val card = card("OVERVIEW")
        card.addView(TextView(this).apply {
            text = VaultLogic.formatDuration(insights.totalTalkSec)
            textSize = 30f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(color(R.color.text))
        })
        card.addView(TextView(this).apply {
            text = "total talk time across " + insights.totalCalls +
                if (insights.totalCalls == 1) " saved call" else " saved calls"
            textSize = 13f
            setTextColor(color(R.color.muted))
            setPadding(0, dp(2), 0, dp(10))
        })
        card.addView(statRow("Average call with talk time",
            VaultLogic.formatDuration(insights.averageTalkSec)))
        card.addView(statRow("Longest single call",
            VaultLogic.formatDuration(insights.longestCallSec)))
        val types = listOf(
            Triple("Incoming", insights.incoming, R.color.green),
            Triple("Outgoing", insights.outgoing, R.color.primary),
            Triple("Missed", insights.missed, R.color.red),
            Triple("Rejected", insights.rejected, R.color.amber),
            Triple("Blocked", insights.blocked, R.color.red),
            Triple("Voicemail", insights.voicemail, R.color.muted)
        ).filter { it.second > 0 }
        val max = types.maxOfOrNull { it.second } ?: 0
        for ((label, count, fill) in types) {
            card.addView(barRow(label, count, max, count.toString(), fill))
        }
        return card
    }

    private fun peopleCard(
        eyebrow: String,
        people: List<VaultLogic.PersonInsight>,
        byTalk: Boolean
    ): LinearLayout {
        val card = card(eyebrow)
        if (people.isEmpty()) {
            card.addView(TextView(this).apply {
                text = "Nothing here yet."
                textSize = 14f
                setTextColor(color(R.color.muted))
            })
            return card
        }
        val max = if (byTalk) {
            (people.maxOfOrNull { it.talkSec } ?: 0L).toInt()
        } else {
            people.maxOfOrNull { it.callCount } ?: 0
        }
        for (person in people) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, dp(6), 0, dp(6))
                isClickable = true
                isFocusable = true
                pressFeedback()
                setOnClickListener {
                    val intent = Intent(this@InsightsActivity, PersonActivity::class.java)
                    intent.putExtra(PersonActivity.EXTRA_NUMBER_NORM, person.numberNorm)
                    startActivity(intent)
                }
            }
            val head = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            head.addView(TextView(this).apply {
                text = person.displayName
                textSize = 15f
                typeface = UiKit.mediumTypeface
                setTextColor(color(R.color.text))
                setSingleLine(true)
                ellipsize = android.text.TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            head.addView(TextView(this).apply {
                text = if (byTalk) {
                    VaultLogic.formatDuration(person.talkSec)
                } else {
                    person.callCount.toString() +
                        if (person.callCount == 1) " call" else " calls"
                }
                textSize = 14f
                typeface = UiKit.mediumTypeface
                setTextColor(color(R.color.text))
            })
            row.addView(head)
            row.addView(TextView(this).apply {
                text = person.numberRaw + "  ·  " +
                    if (byTalk) {
                        person.callCount.toString() +
                            if (person.callCount == 1) " call" else " calls"
                    } else {
                        VaultLogic.formatDuration(person.talkSec) + " talk time"
                    }
                textSize = 12f
                setTextColor(color(R.color.muted))
                setPadding(0, dp(2), 0, dp(6))
            })
            val value = if (byTalk) person.talkSec.toInt() else person.callCount
            val fraction = if (max > 0) value.toFloat() / max.toFloat() else 0f
            val track = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                background = GradientDrawable().apply {
                    cornerRadius = dp(5).toFloat()
                    setColor(color(R.color.input_fill))
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(8))
            }
            if (fraction > 0f) {
                track.addView(View(this).apply {
                    background = GradientDrawable().apply {
                        cornerRadius = dp(5).toFloat()
                        setColor(color(R.color.primary))
                    }
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, fraction))
            }
            if (fraction < 1f) {
                track.addView(View(this),
                    LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f - fraction))
            }
            row.addView(track)
            card.addView(row)
        }
        return card
    }

    private fun hiddenPeopleCard(): LinearLayout {
        val card = card("PEOPLE")
        card.addView(TextView(this).apply {
            text = "Most called people are hidden by your privacy settings. " +
                "Turn on Show call details and Show People menu in the menu " +
                "to see them here."
            textSize = 14f
            setTextColor(color(R.color.muted))
            setLineSpacing(dp(3).toFloat(), 1f)
        })
        return card
    }

    private fun busiestCard(insights: VaultLogic.Insights): LinearLayout {
        val card = card("BUSIEST TIMES")
        if (insights.busiestWeekdayIndex >= 0) {
            card.addView(statRow("Busiest day",
                VaultLogic.WEEKDAY_NAMES[insights.busiestWeekdayIndex] +
                    " (" + insights.busiestWeekdayCalls + ")"))
        }
        if (insights.busiestHour >= 0) {
            card.addView(statRow("Busiest hour",
                VaultLogic.hourLabel(insights.busiestHour) +
                    " (" + insights.busiestHourCalls + ")"))
        }
        val maxDay = insights.weekdayCalls.maxOrNull() ?: 0
        for (i in insights.weekdayCalls.indices) {
            card.addView(barRow(
                VaultLogic.WEEKDAY_NAMES[i].substring(0, 3),
                insights.weekdayCalls[i], maxDay,
                insights.weekdayCalls[i].toString(),
                if (i == insights.busiestWeekdayIndex) R.color.primary else R.color.accent
            ))
        }
        card.addView(TextView(this).apply {
            text = "Calls by hour"
            textSize = 13f
            typeface = UiKit.mediumTypeface
            setTextColor(color(R.color.text))
            setPadding(0, dp(14), 0, dp(6))
        })
        card.addView(BarChartView(
            this, insights.hourCalls, insights.busiestHour,
            color(R.color.primary), color(R.color.input_fill)
        ), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(84)))
        card.addView(chartAxis(listOf("12 AM", "6 AM", "12 PM", "6 PM", "11 PM")))
        return card
    }

    private fun missedCard(insights: VaultLogic.Insights): LinearLayout {
        val card = card("MISSED CALLS")
        card.addView(statRow("Missed calls",
            insights.missed.toString() + " of " + insights.totalCalls +
                " (" + insights.missedPercent + "%)"))
        if (insights.missed == 0) {
            card.addView(TextView(this).apply {
                text = "No missed calls saved. Nice."
                textSize = 14f
                setTextColor(color(R.color.muted))
                setPadding(0, dp(6), 0, 0)
            })
            return card
        }
        if (insights.busiestMissedWeekdayIndex >= 0) {
            card.addView(statRow("Most missed on",
                VaultLogic.WEEKDAY_NAMES[insights.busiestMissedWeekdayIndex] +
                    " (" + insights.missedByWeekday[insights.busiestMissedWeekdayIndex] + ")"))
        }
        if (insights.busiestMissedHour >= 0) {
            card.addView(statRow("Most missed around",
                VaultLogic.hourLabel(insights.busiestMissedHour) +
                    " (" + insights.missedByHour[insights.busiestMissedHour] + ")"))
        }
        val maxDay = insights.missedByWeekday.maxOrNull() ?: 0
        for (i in insights.missedByWeekday.indices) {
            card.addView(barRow(
                VaultLogic.WEEKDAY_NAMES[i].substring(0, 3),
                insights.missedByWeekday[i], maxDay,
                insights.missedByWeekday[i].toString(),
                R.color.red
            ))
        }
        return card
    }

    private fun trendCard(insights: VaultLogic.Insights): LinearLayout {
        val card = card("MONTHLY TREND")
        card.addView(TextView(this).apply {
            text = "Calls per month, last 12 months of saved calls"
            textSize = 13f
            setTextColor(color(R.color.muted))
            setPadding(0, 0, 0, dp(8))
        })
        val values = insights.monthlyTrend.map { it.calls }
        val highlight = values.indices.maxByOrNull { values[it] } ?: -1
        card.addView(BarChartView(
            this, values, highlight,
            color(R.color.primary), color(R.color.input_fill)
        ), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(96)))
        card.addView(chartAxis(insights.monthlyTrend.map {
            it.label.substring(0, 3)
        }))
        for (month in insights.monthlyTrend.reversed()) {
            card.addView(statRow(
                month.label,
                month.calls.toString() +
                    if (month.calls == 1) " call" else " calls" +
                    "  ·  " + month.missed + " missed  ·  " +
                    VaultLogic.formatDuration(month.talkSec)
            ))
        }
        return card
    }

    /** Evenly spread axis labels under a bar chart. */
    private fun chartAxis(labels: List<String>): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(4), 0, dp(4))
        }
        for (label in labels) {
            row.addView(TextView(this).apply {
                text = label
                textSize = 10f
                setTextColor(color(R.color.muted))
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
        }
        return row
    }

    /**
     * Flat native bar chart: one rounded bar per value, the
     * tallest in the full colour and the rest in a soft blend of
     * it over the track colour. Zero values draw a short stub so
     * the axis stays readable.
     */
    private class BarChartView(
        context: Context,
        private val values: List<Int>,
        private val highlightIndex: Int,
        private val fillColor: Int,
        private val trackColor: Int
    ) : View(context) {

        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            if (values.isEmpty() || width == 0 || height == 0) return
            val max = values.maxOrNull() ?: 0
            val slot = width.toFloat() / values.size
            val barWidth = (slot * 0.62f).coerceAtLeast(2f)
            val radius = barWidth / 2f
            val stub = height * 0.04f
            for (i in values.indices) {
                val fraction = if (max > 0) values[i].toFloat() / max.toFloat() else 0f
                val barHeight = (height * fraction).coerceAtLeast(stub)
                val left = i * slot + (slot - barWidth) / 2f
                val top = height - barHeight
                paint.color = if (i == highlightIndex) {
                    fillColor
                } else {
                    UiKit.blendOver(trackColor, fillColor, 0.45f)
                }
                canvas.drawRoundRect(left, top, left + barWidth, height.toFloat(),
                    radius, radius, paint)
            }
        }
    }
}
