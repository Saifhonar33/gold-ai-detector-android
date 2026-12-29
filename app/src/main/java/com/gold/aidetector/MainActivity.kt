
private fun moduleCard(
    icon: String,
    heading: String,
    description: String,
    click: () -> Unit
): View {
    return LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(13), dp(10), dp(10), dp(10))
        background = rounded(panel, 16)

        addView(label(icon, 29, champagne, true))
        addView(label(heading, 12, platinum, true))
        addView(label(description, 10, muted, false))

        isClickable = true
        isFocusable = true
        setOnClickListener { click() }
    }
}
