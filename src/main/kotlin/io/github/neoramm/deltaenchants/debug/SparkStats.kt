package io.github.neoramm.deltaenchants.debug

import me.lucko.spark.api.Spark
import me.lucko.spark.api.SparkProvider
import me.lucko.spark.api.statistic.StatisticWindow.MillisPerTick
import me.lucko.spark.api.statistic.StatisticWindow.TicksPerSecond

class SparkStats private constructor(private val spark: Spark) {

  fun mspt(): Double {
    val statistic = spark.mspt() ?: return -1.0
    val info = statistic.poll(MillisPerTick.SECONDS_10) ?: return -1.0
    return info.mean()
  }

  fun tps(): Double {
    val statistic = spark.tps() ?: return -1.0
    return statistic.poll(TicksPerSecond.SECONDS_10)
  }

  companion object {

    fun create(): SparkStats? = try {
      SparkStats(SparkProvider.get())
    } catch (_: IllegalStateException) {
      null
    } catch (_: LinkageError) {
      null
    }
  }
}
