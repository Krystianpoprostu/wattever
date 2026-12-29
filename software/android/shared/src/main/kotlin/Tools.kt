package pl.licznik.core

import java.io.File
import kotlinx.coroutines.runBlocking

/** Bez telefonu: zamienia GPX na trasę i mapy na karcie SD. Użycie: gpx plik.gpx KATALOG_KARTY [KATALOG_CACHE] */
fun main(a: Array<String>) = runBlocking {
    if (a.size < 3 || a[0] != "gpx") { println("Użycie: gpx plik.gpx KATALOG_KARTY [KATALOG_CACHE]"); return@runBlocking }
    val g = File(a[1]).inputStream().use { parseGpx(it) }; val sd = File(a[2])
    val p = prepare(g.name, g.pts, MapSource(File(a.getOrElse(3) { a[2] + "/cache" }))) { println("mapa ${(it * 100).toInt()}%") }
    File(sd, "routes").mkdirs(); File(sd, "routes/" + File(a[1]).nameWithoutExtension.take(40) + ".bmr").writeBytes(p.route)
    for ((t, b) in p.tiles) File(sd, "maps/${t.x}/${t.y}.bmt").apply { parentFile.mkdirs() }.writeBytes(b)
    println("Trasa ${(length(g.pts) / 100).toInt() / 10.0} km, skrętów ${p.cueCount}, kafelków ${p.tiles.size}, ${p.tiles.values.sumOf { it.size } / 1024} KB. $OSM_CREDIT")
}
