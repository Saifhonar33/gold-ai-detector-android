import android.view.View
import android.view.Gravity
import android.widget.LinearLayout

private fun moduleCard(
    icon: String,
    heading: String,
    description: String,
    click: () -> Unit
): View {

    val card = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_VERTICAL

        setPadding(
            dp(13),
            dp(10),
            dp(10),
            dp(10)
        )

        background = rounded(panel2, 16)

        isClickable = true
        isFocusable = true

        setOnClickListener {
            click()
        }
    }

    card.addView(
        label(icon, 29, champagne, true)
    )

    card.addView(
        label(heading, 12, platinum, true)
    )

    card.addView(
        label(description, 10, muted, false)
    )

    return card
}
