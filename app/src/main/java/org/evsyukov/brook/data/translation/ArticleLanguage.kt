package org.evsyukov.brook.data.translation

import com.optimaize.langdetect.LanguageDetectorBuilder
import com.optimaize.langdetect.ngram.NgramExtractors
import com.optimaize.langdetect.profiles.LanguageProfileReader
import com.optimaize.langdetect.text.CommonTextObjectFactories
import org.jsoup.nodes.Element

private val detector by lazy {
    LanguageDetectorBuilder.create(NgramExtractors.standard())
        .withProfiles(LanguageProfileReader().readAllBuiltIn())
        .seed(0)
        .minimalConfidence(0.95)
        .build()
}
private val detectorText = CommonTextObjectFactories.forDetectingOnLargeText()

internal fun articleLanguage(body: Element, title: String): String? {
    val prose = body.clone().apply { select("pre, code").remove() }.text()
    val sample = detectorText.forText(prose.take(4_000))
    // shortcut: classify one dominant language; segment mixed-language articles when supported.
    val text = if (sample.count(Char::isLetter) >= 24) sample else detectorText.forText("$title $prose".take(4_000))
    if (text.count(Char::isLetter) < 12) return null
    return detector.detect(text).orNull()?.language
}