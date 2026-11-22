package com.studyapp.engine

import java.text.Normalizer
import java.util.Locale

data class KeywordFeedback(val available: Boolean, val matched: List<String>, val missing: List<String>, val requiredMissing: List<String>, val coverage: Int, val meetsGuide: Boolean)
object RecallGuidance {
    fun normalize(value: String): String = Regex("[^\\p{L}\\p{M}\\p{N}]+").replace(Normalizer.normalize(value, Normalizer.Form.NFKC).lowercase(Locale.ROOT), " ").trim()
    fun evaluate(response: String, policy: KeywordPolicy): KeywordFeedback {
        policy.validate()
        val terms = policy.required + policy.supporting
        if (terms.isEmpty()) return KeywordFeedback(false, emptyList(), emptyList(), emptyList(), 0, false)
        val body = " ${normalize(response)} "
        fun matches(term: String) = body.contains(" ${normalize(term)} ")
        val matched = terms.filter(::matches)
        val missing = terms.filterNot(::matches)
        val requiredMissing = policy.required.filterNot(::matches)
        val coverage = matched.size * 100 / terms.size
        return KeywordFeedback(true, matched, missing, requiredMissing, coverage, requiredMissing.isEmpty() && matched.size * 100 >= policy.threshold * terms.size)
    }
}
