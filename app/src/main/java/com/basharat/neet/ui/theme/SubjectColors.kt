package com.basharat.neet.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import com.basharat.neet.data.Subject
import ui.feice.mochi.ios.LocalIosPalette

/** One flat iOS system colour per subject. Resolves for light and dark automatically. */
@Composable
@ReadOnlyComposable
fun subjectColor(subject: Subject): Color {
    val p = LocalIosPalette.current
    return when (subject) {
        Subject.PHYSICS -> p.blue
        Subject.CHEMISTRY -> p.orange
        Subject.BOTANY -> p.green
        Subject.ZOOLOGY -> p.pink
    }
}

/** Lucide icon name per subject. */
fun subjectIcon(subject: Subject): String = when (subject) {
    Subject.PHYSICS -> "atom"
    Subject.CHEMISTRY -> "flask-conical"
    Subject.BOTANY -> "sprout"
    Subject.ZOOLOGY -> "paw-print"
}
