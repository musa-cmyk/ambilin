package com.musacmyk.ambilin.standar

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration

/** An attribution text in which "Ruang Digital" opens the maker's website. */
fun kredit(teks: String): AnnotatedString = buildAnnotatedString {
    append(teks)
    val awal = teks.indexOf(StandarConfig.BRAND)
    if (awal >= 0) addLink(LinkAnnotation.Url(StandarConfig.BRAND_URL, TextLinkStyles(SpanStyle(textDecoration = TextDecoration.Underline))), awal, awal + StandarConfig.BRAND.length)
}
