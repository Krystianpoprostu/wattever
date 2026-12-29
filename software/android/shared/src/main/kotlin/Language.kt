package pl.licznik.core

/** Język napisów, także w błędach z tej biblioteki. */
object Jezyk { @Volatile var en = false }
fun tr(pl: String, en: String) = if (Jezyk.en) en else pl
