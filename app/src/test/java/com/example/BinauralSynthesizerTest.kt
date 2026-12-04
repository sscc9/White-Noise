package com.example

import com.example.audio.BinauralSynthesizer
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.sqrt

class BinauralSynthesizerTest {

  @Test
  fun allThemes_haveZeroClippingAndBalancedStereo() {
    val sr = 44100.0
    val testPoints = mapOf(
      1 to Pair(18.0 * 60.0, 60.0 * 60.0), // Theme 1 after 15m stereo noise + 2nd layer
      2 to Pair(12.0 * 60.0, 45.0 * 60.0), // Theme 2 receding beacon active
      3 to Pair(10.0 * 60.0, 30.0 * 60.0), // Theme 3 sub-bass + Shepard + reverb
      4 to Pair(5.0 * 60.0, -1.0),         // Theme 4 brown noise + 8Hz Alpha
      5 to Pair(15.0 * 60.0, 40.0 * 60.0), // Theme 5 dual-carrier hypnagogic interference
      6 to Pair(5.0 * 60.0, 480.0 * 60.0)  // Theme 6 sleep induction
    )

    for ((themeId, timing) in testPoints) {
      val synth = BinauralSynthesizer()
      synth.reset()
      synth.setFade(true)

      val warmupSamples = (sr * 2.5).toInt()
      val measureSamples = (sr * 4.0).toInt()
      var t = timing.first
      val totalDur = timing.second

      for (i in 0 until warmupSamples) {
        synth.nextSample(themeId, t, totalDur, true, 0.50f, 4.5f, 6.0f)
        t += 1.0 / sr
      }

      var maxPeak = 0f
      var sumSqL = 0.0
      var sumSqR = 0.0

      for (i in 0 until measureSamples) {
        synth.nextSample(themeId, t, totalDur, true, 0.50f, 4.5f, 6.0f)
        val l = synth.outL
        val r = synth.outR
        val peak = maxOf(abs(l), abs(r))
        if (peak > maxPeak) maxPeak = peak
        sumSqL += (l * l).toDouble()
        sumSqR += (r * r).toDouble()
        t += 1.0 / sr
      }

      val rmsL = sqrt(sumSqL / measureSamples)
      val rmsR = sqrt(sumSqR / measureSamples)
      val diffDb = abs(20.0 * (ln(rmsL + 1e-12) - ln(rmsR + 1e-12)) / ln(10.0))

      assertTrue("Theme $themeId peak too high: $maxPeak", maxPeak < 0.85f)
      assertTrue("Theme $themeId silent: rmsL=$rmsL", rmsL > 0.01)
      assertTrue("Theme $themeId L/R imbalance: ${diffDb}dB", diffDb < 1.2)
    }
  }
}
