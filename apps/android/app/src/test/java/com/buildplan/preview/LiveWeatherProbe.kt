package com.buildplan.preview

import com.buildplan.preview.presentation.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.net.URL
import java.time.Instant

/** Asks the real services, only when told to (`WEATHER=1`): the suite itself never touches the network. */
class LiveWeatherProbe {
    @Test fun whatIsOutsideNow() {
        assumeTrue(System.getenv("WEATHER") == "1")
        val now = Instant.now()
        val depths = GroundSnow.bulletins.flatMap { GroundSnow.parse(URL(it).readText(), now) }
        println("snow: " + depths.joinToString { "${it.station}=${it.cm}" })
        val gauges = RainGauge.read(File("src/main/assets/weather/gauges.txt").readText())
        for (city in HouseClimate.stations.take(4)) {
            val metar = HouseClimate.parse(URL("https://tgftp.nws.noaa.gov/data/observations/metar/stations/${city.code}.TXT").readText(), city, now)
            val gauge = RainGauge.near(gauges, city.at).first()
            val text = URL(RainGauge.url(gauge.code)).readText()
            val rain = Rainfall.of(gauge, now) { name -> Regex("\"$name\":\"([^\"]*)\"").find(text)?.groupValues?.get(1) }
            println("${city.name}: $metar $rain ${GroundSnow.nearest(depths, city.at, now)?.second} -> ${Outside.of(metar, 0.0, rain, GroundSnow.nearest(depths, city.at, now)?.second)}")
        }
    }
}
