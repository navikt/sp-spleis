package no.nav.helse.spleis.speil

/** Som `associateBy`, men beholder det første elementet når flere har samme nøkkel, slik `firstOrNull` gjør. */
internal inline fun <T, K> Iterable<T>.associateByFørste(nøkkel: (T) -> K): Map<K, T> =
    buildMap { this@associateByFørste.forEach { putIfAbsent(nøkkel(it), it) } }
