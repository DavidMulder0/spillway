package com.spillway.ui.theme

import android.graphics.Typeface
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.spillway.R
import com.spillway.model.WidgetFont

private val SansCondensedFamily = FontFamily(Typeface.create("sans-serif-condensed", Typeface.NORMAL))
private val SansLightFamily = FontFamily(Typeface.create("sans-serif-light", Typeface.NORMAL))

private val SyneFamily = FontFamily(
    Font(R.font.syne_regular, FontWeight.Normal),
    Font(R.font.syne_bold, FontWeight.Bold)
)
private val SyneMonoFamily = FontFamily(
    Font(R.font.syne_mono_regular, FontWeight.Normal)
)
private val SyneTactileFamily = FontFamily(
    Font(R.font.syne_tactile_regular, FontWeight.Normal)
)
private val InterFamily = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_bold, FontWeight.Bold)
)
private val Vt323Family = FontFamily(
    Font(R.font.vt323_regular, FontWeight.Normal)
)
private val CormorantScFamily = FontFamily(
    Font(R.font.cormorant_sc_regular, FontWeight.Normal),
    Font(R.font.cormorant_sc_bold, FontWeight.Bold)
)
private val FrauncesFamily = FontFamily(
    Font(R.font.fraunces_regular, FontWeight.Normal),
    Font(R.font.fraunces_bold, FontWeight.Bold)
)
private val FredokaFamily = FontFamily(
    Font(R.font.fredoka_regular, FontWeight.Normal),
    Font(R.font.fredoka_bold, FontWeight.Bold)
)

fun WidgetFont.toComposeFontFamily(): FontFamily = when (this) {
    WidgetFont.DEFAULT -> FontFamily.Default
    WidgetFont.SERIF -> FontFamily.Serif
    WidgetFont.MONOSPACE -> FontFamily.Monospace
    WidgetFont.SANS_CONDENSED -> SansCondensedFamily
    WidgetFont.SANS_LIGHT -> SansLightFamily
    WidgetFont.SYNE -> SyneFamily
    WidgetFont.SYNE_MONO -> SyneMonoFamily
    WidgetFont.SYNE_TACTILE -> SyneTactileFamily
    WidgetFont.INTER -> InterFamily
    WidgetFont.VT323 -> Vt323Family
    WidgetFont.CORMORANT_SC -> CormorantScFamily
    WidgetFont.FRAUNCES -> FrauncesFamily
    WidgetFont.FREDOKA -> FredokaFamily
}
