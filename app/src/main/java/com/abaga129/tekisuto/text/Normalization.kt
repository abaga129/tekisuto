package com.abaga129.tekisuto.text

import java.text.Normalizer

/**
 * Folds width variants: full-width ASCII becomes ASCII, half-width katakana becomes
 * full-width, and the ideographic space becomes a plain space (Unicode NFKC).
 */
fun normalizeFullWidth(input: String): String = Normalizer.normalize(input, Normalizer.Form.NFKC)
