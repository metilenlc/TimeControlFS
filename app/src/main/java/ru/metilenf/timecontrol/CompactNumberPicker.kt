package ru.metilenf.timecontrol

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.toColorInt
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

class CompactNumberPicker @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : LinearLayout(context, attrs, defStyleAttr) {

    private val handler = Handler(Looper.getMainLooper())

    private val upButton: TextView
    private val downButton: TextView
    private val valueView: TextView

    private var currentValue = 0

    var minValue = 0
        set(newValue) {
            require(newValue <= maxValue)
            field = newValue
            value = currentValue
        }

    var maxValue = 24
        set(newValue) {
            require(newValue >= minValue)
            field = newValue
            value = currentValue
        }

    var wrapSelectorWheel = true

    // Множитель отображаемого значения
    var displayMultiplier = 1
        set(newValue) {
            require(newValue > 0)
            field = newValue
            updateDisplay()
        }

    var value: Int
        get() = currentValue
        set(newValue) {
            currentValue = newValue.coerceIn(
                minValue,
                maxValue
            )
            updateDisplay()
        }

    private var valueChangeListener:
            ((Int, Int) -> Unit)? = null

    private var repeatDirection = 0

    private val repeatRunnable = object : Runnable {

        override fun run() {
            if (isEnabled && repeatDirection != 0) {
                changeValue(repeatDirection)
                handler.postDelayed(this, 100L)
            }
        }
    }

    init {

        orientation = VERTICAL
        gravity = Gravity.CENTER

        minimumHeight = dp(176)

        upButton = createArrowButton("▲")
        downButton = createArrowButton("▼")

        upButton.contentDescription = "Увеличить"
        downButton.contentDescription = "Уменьшить"

        valueView = TextView(context).apply {

            gravity = Gravity.CENTER

            textSize = 56f

            setTextColor(Color.WHITE)

            typeface = Typeface.create(
                Typeface.MONOSPACE,
                Typeface.BOLD
            )

            includeFontPadding = false
            minimumHeight = dp(72)
            maxLines = 1

            layoutParams = LayoutParams(
                LayoutParams.MATCH_PARENT,
                LayoutParams.WRAP_CONTENT,
                1f
            )

            setAutoSizeTextTypeUniformWithConfiguration(
                24,
                56,
                1,
                TypedValue.COMPLEX_UNIT_SP
            )
        }

        addView(upButton)
        addView(valueView)
        addView(downButton)

        configureArrow(upButton, 1)
        configureArrow(downButton, -1)

        configureSwipe()

        updateDisplay()
    }

    private fun createArrowButton(
        symbol: String
    ): TextView {

        val shape = GradientDrawable().apply {

            setColor("#30363D".toColorInt())

            cornerRadius = dp(8).toFloat()
        }

        val ripple = RippleDrawable(
            ColorStateList.valueOf(
                "#55FFFFFF".toColorInt()
            ),
            shape,
            null
        )

        return TextView(context).apply {

            text = symbol
            textSize = 26f

            gravity = Gravity.CENTER

            setTextColor(
                "#C4D5F5".toColorInt()
            )

            includeFontPadding = false

            background = ripple

            isClickable = true
            isFocusable = true

            layoutParams = LayoutParams(
                LayoutParams.MATCH_PARENT,
                dp(48)
            ).apply {

                setMargins(
                    dp(2),
                    dp(2),
                    dp(2),
                    dp(2)
                )
            }
        }
    }

    private fun configureArrow(
        button: TextView,
        direction: Int
    ) {

        button.setOnClickListener {
            if (isEnabled) {
                changeValue(direction)
            }
        }

        button.setOnTouchListener { view, event ->

            if (!isEnabled) {
                return@setOnTouchListener true
            }

            when (event.actionMasked) {

                MotionEvent.ACTION_DOWN -> {

                    parent?.requestDisallowInterceptTouchEvent(
                        true
                    )

                    view.isPressed = true

                    changeValue(direction)

                    stopRepeat()

                    repeatDirection = direction

                    handler.postDelayed(
                        repeatRunnable,
                        400L
                    )

                    true
                }

                MotionEvent.ACTION_UP,
                MotionEvent.ACTION_CANCEL -> {

                    view.isPressed = false

                    stopRepeat()

                    parent?.requestDisallowInterceptTouchEvent(
                        false
                    )

                    true
                }

                else -> true
            }
        }
    }

    private fun configureSwipe() {

        var lastY = 0f

        var accumulatedDistance = 0f

        val threshold = dp(24).toFloat()

        valueView.setOnTouchListener { _, event ->

            if (!isEnabled) {
                return@setOnTouchListener true
            }

            when (event.actionMasked) {

                MotionEvent.ACTION_DOWN -> {

                    parent?.requestDisallowInterceptTouchEvent(
                        true
                    )

                    lastY = event.y

                    accumulatedDistance = 0f

                    true
                }

                MotionEvent.ACTION_MOVE -> {

                    accumulatedDistance += lastY - event.y

                    lastY = event.y

                    while (
                        abs(accumulatedDistance) >= threshold
                    ) {

                        if (accumulatedDistance > 0) {

                            changeValue(1)

                            accumulatedDistance -= threshold

                        } else {

                            changeValue(-1)

                            accumulatedDistance += threshold
                        }
                    }

                    true
                }

                MotionEvent.ACTION_UP,
                MotionEvent.ACTION_CANCEL -> {

                    accumulatedDistance = 0f

                    parent?.requestDisallowInterceptTouchEvent(
                        false
                    )

                    true
                }

                else -> true
            }
        }
    }

    private fun changeValue(direction: Int) {

        val oldValue = currentValue

        var newValue = currentValue + direction

        if (wrapSelectorWheel) {

            if (newValue > maxValue) {
                newValue = minValue
            }

            if (newValue < minValue) {
                newValue = maxValue
            }

        } else {

            newValue = newValue.coerceIn(
                minValue,
                maxValue
            )
        }

        if (newValue != oldValue) {

            currentValue = newValue

            updateDisplay()

            valueChangeListener?.invoke(
                oldValue,
                newValue
            )
        }
    }

    fun setOnValueChangedListener(
        listener: ((Int, Int) -> Unit)?
    ) {
        valueChangeListener = listener
    }

    private fun updateDisplay() {

        val displayedValue =
            currentValue * displayMultiplier

        valueView.text = String.format(
            Locale.ROOT,
            "%02d",
            displayedValue
        )
    }

    private fun stopRepeat() {

        repeatDirection = 0

        handler.removeCallbacks(repeatRunnable)
    }

    override fun setEnabled(enabled: Boolean) {

        super.setEnabled(enabled)

        for (index in 0 until childCount) {
            getChildAt(index).isEnabled = enabled
        }

        alpha = if (enabled) 1f else 0.4f

        if (!enabled) {
            stopRepeat()
        }
    }

    override fun onDetachedFromWindow() {

        stopRepeat()

        super.onDetachedFromWindow()
    }

    private fun dp(value: Int): Int {

        return (
            value * resources.displayMetrics.density
        ).roundToInt()
    }
}