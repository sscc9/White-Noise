package com.example.audio

import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

class BinauralSynthesizer {
    private val sampleRate = 44100.0

    // Theme 1 state: Mind Awake / Body Asleep (Focus 10 style)
    private var t1PhaseL = 0.0
    private var t1PhaseR = 0.0
    private var t1PhaseL2 = 0.0
    private var t1PhaseR2 = 0.0
    private var t1AmPhase = 0.0
    private var promptPhase = 0.0
    private var promptSamplesLeft = 0L
    private var promptTriggered28 = false
    private var promptTriggered40 = false

    // Theme 2 state: Spatial Dissociation
    private var t2PhaseL = 0.0
    private var t2PhaseR = 0.0
    private var t2OctavePhaseL = 0.0
    private var t2OctavePhaseR = 0.0
    private var t2FarAwayPhase = 0.0
    private var t2FarPulsePhase = 0.0
    private var t2LfoPhase = 0.0
    private val svfLeft = StateVariableFilter()
    private val svfRight = StateVariableFilter()
    private val reverb2Left = SchroederReverb(
        combDelays = intArrayOf(1116, 1356, 1422, 1656),
        allPassDelays = intArrayOf(225, 341),
        combFeedback = 0.85f,
        damp = 0.30f
    )
    private val reverb2Right = SchroederReverb(
        combDelays = intArrayOf(1187, 1311, 1481, 1613),
        allPassDelays = intArrayOf(251, 317),
        combFeedback = 0.85f,
        damp = 0.30f
    )

    // Theme 3 state: Vastness & Cosmic Awe
    private var t3PhaseL = 0.0
    private var t3PhaseR = 0.0
    private var t3SubPhase = 0.0
    private var t3SubFadeSamples = 0L
    private var t3SwellPhase = 0.0
    private val shepardPhases = DoubleArray(6) { 0.0 }
    private val svf3Shepard = StateVariableFilter()
    private val reverb3Left = SchroederReverb(
        combDelays = intArrayOf(1116, 1356, 1422, 1656),
        allPassDelays = intArrayOf(225, 341),
        combFeedback = 0.86f,
        damp = 0.35f
    )
    private val reverb3Right = SchroederReverb(
        combDelays = intArrayOf(1187, 1311, 1481, 1613),
        allPassDelays = intArrayOf(251, 317),
        combFeedback = 0.86f,
        damp = 0.35f
    )

    // Theme 4 state: Deep Writing Flow
    private var t4PhaseL = 0.0
    private var t4PhaseR = 0.0

    // Theme 5 state: Hypnagogic Free-Association
    private var t5PhaseL = 0.0
    private var t5PhaseR = 0.0
    private var t5PhaseL2 = 0.0
    private var t5PhaseR2 = 0.0
    private var t5DriftPhase = 0.0

    // Theme 6 state: Overnight Lucid Dreaming (TLR)
    private var t6PhaseL = 0.0
    private var t6PhaseR = 0.0
    private var theme6PromptPhase = 0.0
    private var theme6PromptHarmPhase = 0.0
    private var theme6PromptSamplesLeft = 0L
    private var theme6PromptIntervalSamplesLeft = 0L

    // Independent stereo warm noise beds (stepped strictly once per sample)
    private val noiseBedL = WarmNoiseGenerator(12345L)
    private val noiseBedR = WarmNoiseGenerator(67890L)
    private var curPinkL = 0f
    private var curPinkR = 0f
    private var curBrownL = 0f
    private var curBrownR = 0f

    // Master Fade
    private var currentFadeGain = 0f
    private var targetFadeGain = 1f

    // Theme Switch / Transition State (Linear Cross-Fade = 2.0 seconds)
    private var activeThemeId = -1
    private var prevThemeId = -1
    private var transitionProgress = 1.0f
    private val transitionDurationSamples = (44100.0 * 2.0).toFloat()

    // Zero-allocation stereo output properties
    var outL: Float = 0f
    var outR: Float = 0f

    // Intermediate theme output fields to avoid allocations during cross-fade
    private var outThemeL = 0f
    private var outThemeR = 0f

    init {
        randomizeShepardPhases()
    }

    private fun randomizeShepardPhases() {
        val rand = Random(202612L)
        for (i in 0..5) {
            shepardPhases[i] = rand.nextDouble() * 2.0 * PI
        }
    }

    fun reset() {
        t1PhaseL = 0.0
        t1PhaseR = 0.0
        t1PhaseL2 = 0.0
        t1PhaseR2 = 0.0
        t1AmPhase = 0.0
        promptPhase = 0.0
        promptSamplesLeft = 0L
        promptTriggered28 = false
        promptTriggered40 = false

        t2PhaseL = 0.0
        t2PhaseR = 0.0
        t2OctavePhaseL = 0.0
        t2OctavePhaseR = 0.0
        t2FarAwayPhase = 0.0
        t2FarPulsePhase = 0.0
        t2LfoPhase = 0.0
        svfLeft.reset()
        svfRight.reset()
        reverb2Left.reset()
        reverb2Right.reset()

        t3PhaseL = 0.0
        t3PhaseR = 0.0
        t3SubPhase = 0.0
        t3SubFadeSamples = 0L
        t3SwellPhase = 0.0
        svf3Shepard.reset()
        reverb3Left.reset()
        reverb3Right.reset()
        randomizeShepardPhases()

        t4PhaseL = 0.0
        t4PhaseR = 0.0

        t5PhaseL = 0.0
        t5PhaseR = 0.0
        t5PhaseL2 = 0.0
        t5PhaseR2 = 0.0
        t5DriftPhase = 0.0

        t6PhaseL = 0.0
        t6PhaseR = 0.0
        theme6PromptPhase = 0.0
        theme6PromptHarmPhase = 0.0
        theme6PromptSamplesLeft = 0L
        theme6PromptIntervalSamplesLeft = 0L

        noiseBedL.reset()
        noiseBedR.reset()

        currentFadeGain = 0f
        targetFadeGain = 1f
        activeThemeId = -1
        prevThemeId = -1
        transitionProgress = 1.0f
    }

    fun setFade(fadeIn: Boolean) {
        targetFadeGain = if (fadeIn) 1f else 0f
    }

    fun isFadeOutComplete(): Boolean {
        return targetFadeGain == 0f && currentFadeGain <= 0.001f
    }

    fun nextSample(
        themeId: Int,
        elapsedSeconds: Double,
        totalDurationSeconds: Double,
        promptEnabled: Boolean,
        calibrationVolume: Float,
        alarmTimeA: Float,
        alarmTimeB: Float
    ) {
        val fadeStep = 1.0f / (sampleRate.toFloat() * 2.0f)
        if (currentFadeGain < targetFadeGain) {
            currentFadeGain = (currentFadeGain + fadeStep).coerceAtMost(targetFadeGain)
        } else if (currentFadeGain > targetFadeGain) {
            currentFadeGain = (currentFadeGain - fadeStep).coerceAtLeast(targetFadeGain)
        }

        // Advance stereo warm noise generators strictly once per audio frame
        noiseBedL.step()
        noiseBedR.step()
        curPinkL = noiseBedL.warmPink
        curPinkR = noiseBedR.warmPink
        curBrownL = noiseBedL.warmBrown
        curBrownR = noiseBedR.warmBrown

        if (activeThemeId == -1) {
            activeThemeId = themeId
            prevThemeId = -1
            transitionProgress = 1.0f
        } else if (themeId != activeThemeId) {
            prevThemeId = activeThemeId
            activeThemeId = themeId
            transitionProgress = 0.0f
        }

        if (transitionProgress < 1.0f) {
            val step = 1.0f / transitionDurationSamples
            transitionProgress = (transitionProgress + step).coerceAtMost(1.0f)
        }

        val sampleL: Float
        val sampleR: Float

        if (transitionProgress < 1.0f && prevThemeId != -1) {
            generateThemeSample(
                prevThemeId,
                elapsedSeconds,
                totalDurationSeconds,
                promptEnabled,
                calibrationVolume,
                alarmTimeA,
                alarmTimeB
            )
            val pL = outThemeL
            val pR = outThemeR

            generateThemeSample(
                activeThemeId,
                elapsedSeconds,
                totalDurationSeconds,
                promptEnabled,
                calibrationVolume,
                alarmTimeA,
                alarmTimeB
            )
            val aL = outThemeL
            val aR = outThemeR

            sampleL = pL * (1.0f - transitionProgress) + aL * transitionProgress
            sampleR = pR * (1.0f - transitionProgress) + aR * transitionProgress
        } else {
            generateThemeSample(
                activeThemeId,
                elapsedSeconds,
                totalDurationSeconds,
                promptEnabled,
                calibrationVolume,
                alarmTimeA,
                alarmTimeB
            )
            sampleL = outThemeL
            sampleR = outThemeR
        }

        val fadedL = sampleL * currentFadeGain
        val fadedR = sampleR * currentFadeGain

        // Transparent soft-knee safety ceiling (strictly linear below 0.80f -> 0% THD on normal playback)
        outL = softKneeLimit(fadedL)
        outR = softKneeLimit(fadedR)
    }

    private fun generateThemeSample(
        themeId: Int,
        elapsedSeconds: Double,
        totalDurationSeconds: Double,
        promptEnabled: Boolean,
        calibrationVolume: Float,
        alarmTimeA: Float,
        alarmTimeB: Float
    ) {
        var sampleL = 0f
        var sampleR = 0f

        // User-adjustable binaural beat & prompt intensity (50% default -> 0.90x studio balance)
        val beatGain = (calibrationVolume * 1.80f).coerceIn(0.0f, 1.80f)

        when (themeId) {
            1 -> {
                // Theme 1: 身心分离 (Focus 10: Mind Awake / Body Asleep)
                val carrier = 100.0
                val ratio = if (totalDurationSeconds > 0.0) {
                    (elapsedSeconds / totalDurationSeconds).coerceIn(0.0, 1.0)
                } else {
                    0.0
                }
                val diff = when {
                    ratio < 0.1667 -> lerp(10.0, 6.0, ratio / 0.1667)
                    ratio < 0.25 -> lerp(6.0, 4.5, (ratio - 0.1667) / (0.25 - 0.1667))
                    ratio < 0.8333 -> 4.5
                    else -> lerp(4.5, 8.0, (ratio - 0.8333) / (1.0 - 0.8333))
                }

                t1PhaseL = advancePhase(t1PhaseL, carrier)
                t1PhaseR = advancePhase(t1PhaseR, carrier + diff)

                // Deep Theta body-relaxation carrier tucked warmly inside noise bed
                var bodyL = sin(t1PhaseL).toFloat() * 0.18f * beatGain
                var bodyR = sin(t1PhaseR).toFloat() * 0.18f * beatGain

                // Upper Beta awareness layer starting at 15th minute (200 Hz carrier, 15 Hz diff)
                val t15 = 15.0 * 60.0
                var mindL = 0f
                var mindR = 0f
                if (elapsedSeconds >= t15) {
                    val fade2 = smoothStep(((elapsedSeconds - t15) / 60.0).coerceIn(0.0, 1.0).toFloat())
                    t1PhaseL2 = advancePhase(t1PhaseL2, 200.0)
                    t1PhaseR2 = advancePhase(t1PhaseR2, 200.0 + 15.0)
                    mindL = sin(t1PhaseL2).toFloat() * 0.055f * fade2 * beatGain
                    mindR = sin(t1PhaseR2).toFloat() * 0.055f * fade2 * beatGain
                }

                // Gentle 16 Hz AM awareness shimmer (22m -> 47m), applied primarily to upper awareness layer
                // so the deep 4.5 Hz Theta body layer remains calm and non-fatiguing
                val amDepth = when {
                    elapsedSeconds < 1320.0 -> 0f
                    elapsedSeconds < 1500.0 -> smoothStep(((elapsedSeconds - 1320.0) / 180.0).toFloat())
                    elapsedSeconds < 2700.0 -> 1.0f
                    elapsedSeconds < 2820.0 -> 1.0f - smoothStep(((elapsedSeconds - 2700.0) / 120.0).toFloat())
                    else -> 0f
                }

                if (amDepth > 0f) {
                    t1AmPhase = advancePhase(t1AmPhase, 16.0)
                    val modWave = 0.5f + 0.5f * sin(t1AmPhase).toFloat()
                    mindL *= (1f - 0.22f * amDepth * modWave)
                    mindR *= (1f - 0.22f * amDepth * modWave)
                    bodyL *= (1f - 0.06f * amDepth * modWave)
                    bodyR *= (1f - 0.06f * amDepth * modWave)
                }

                // Warm pink+brown noise bed: centered before 15m, smoothly widening to decorrelated stereo after 15m
                // Uses pre-stepped curPinkL/R and curBrownL/R so neither channel is ever double-sampled
                val bedL = curPinkL * 0.30f + curBrownL * 0.14f
                val bedR = curPinkR * 0.30f + curBrownR * 0.14f
                val centerBed = (bedL + bedR) * 0.5f
                val stereoWidth = if (elapsedSeconds < t15) {
                    0.15f
                } else {
                    0.15f + 0.85f * smoothStep(((elapsedSeconds - t15) / 15.0).coerceIn(0.0, 1.0).toFloat())
                }
                val noiseL = centerBed * (1f - stereoWidth) + bedL * stereoWidth
                val noiseR = centerBed * (1f - stereoWidth) + bedR * stereoWidth

                sampleL = bodyL + mindL + noiseL
                sampleR = bodyR + mindR + noiseR

                // Soft raised-cosine separation cue at 28m and 40m (550 Hz -> 440 Hz, non-startling)
                if (promptEnabled) {
                    if (abs(elapsedSeconds - 1680.0) < 0.1 && !promptTriggered28) {
                        promptTriggered28 = true
                        promptSamplesLeft = (sampleRate * 1.6).toLong()
                        promptPhase = 0.0
                    }
                    if (abs(elapsedSeconds - 2400.0) < 0.1 && !promptTriggered40) {
                        promptTriggered40 = true
                        promptSamplesLeft = (sampleRate * 1.6).toLong()
                        promptPhase = 0.0
                    }

                    if (promptSamplesLeft > 0L) {
                        val totalPromptSamples = (sampleRate * 1.6).toLong()
                        val toneLength = (sampleRate * 0.8).toLong()
                        val elapsedSamples = totalPromptSamples - promptSamplesLeft
                        val inToneSamples = elapsedSamples % toneLength
                        val isFirstTone = elapsedSamples < toneLength
                        val freq = if (isFirstTone) 528.0 else 432.0

                        promptPhase = advancePhase(promptPhase, freq)
                        val env = raisedCosineBell(inToneSamples, toneLength)
                        val promptValue = sin(promptPhase).toFloat() * env * 0.11f * beatGain
                        sampleL += promptValue
                        sampleR += promptValue
                        promptSamplesLeft--
                    }
                }
            }
            2 -> {
                // Theme 2: 抽离 (Spatial Dissociation)
                val carrier = 90.0
                // Continuous curve without the 8-minute 0.5 Hz jump
                val diff = when {
                    elapsedSeconds < 480.0 -> lerp(9.0, 5.0, elapsedSeconds / 480.0)
                    elapsedSeconds < 720.0 -> lerp(5.0, 4.5, (elapsedSeconds - 480.0) / 240.0)
                    elapsedSeconds < 2400.0 -> 4.5
                    else -> lerp(4.5, 7.0, ((elapsedSeconds - 2400.0) / 300.0).coerceIn(0.0, 1.0))
                }

                t2PhaseL = advancePhase(t2PhaseL, carrier)
                t2PhaseR = advancePhase(t2PhaseR, carrier + diff)
                // Subtle 2nd harmonic warmth so small earbuds with 90Hz roll-off still convey the Theta beat clearly
                t2OctavePhaseL = advancePhase(t2OctavePhaseL, carrier * 2.0)
                t2OctavePhaseR = advancePhase(t2OctavePhaseR, (carrier + diff) * 2.0)

                val bL = (sin(t2PhaseL).toFloat() * 0.17f + sin(t2OctavePhaseL).toFloat() * 0.035f) * beatGain
                val bR = (sin(t2PhaseR).toFloat() * 0.17f + sin(t2OctavePhaseR).toFloat() * 0.035f) * beatGain

                // Receding acoustic beacon (8m -> 40m): slow breathing pulses receding into deep space
                // Prevents auditory habituation while strengthening distance perception cues
                val t8 = 8.0 * 60.0
                val t33 = 33.0 * 60.0
                val t40 = 40.0 * 60.0
                var farL = 0f
                var farR = 0f

                if (elapsedSeconds >= t8 && elapsedSeconds < t40) {
                    t2FarAwayPhase = advancePhase(t2FarAwayPhase, 220.0)
                    t2FarPulsePhase = advancePhase(t2FarPulsePhase, 1.0 / 16.0) // 16-second gentle wave pulse
                    val pulseEnv = 0.35f + 0.65f * (0.5f - 0.5f * cos(t2FarPulsePhase).toFloat())
                    val rawFar = sin(t2FarAwayPhase).toFloat() * pulseEnv

                    val t = ((elapsedSeconds - t8) / (25.0 * 60.0)).coerceIn(0.0, 1.0).toFloat()
                    val entryFade = smoothStep(((elapsedSeconds - t8) / 10.0).coerceIn(0.0, 1.0).toFloat())

                    val baseVol = 0.11f + (0.025f - 0.11f) * t
                    val targetVol = if (elapsedSeconds < t33) {
                        baseVol * entryFade
                    } else {
                        val fadeOutT = smoothStep(((elapsedSeconds - t33) / (7.0 * 60.0)).coerceIn(0.0, 1.0).toFloat())
                        0.025f * (1f - fadeOutT)
                    } * beatGain

                    val cutoff = 1800f + (380f - 1800f) * t
                    val reverbWet = 0.25f + (0.88f - 0.25f) * t

                    val filteredL = svfLeft.processLowPass(rawFar, cutoff, sampleRate.toFloat())
                    val filteredR = svfRight.processLowPass(rawFar, cutoff, sampleRate.toFloat())

                    val revOutL = reverb2Left.process(filteredL)
                    val revOutR = reverb2Right.process(filteredR)

                    farL = (filteredL * (1f - reverbWet) + revOutL * reverbWet) * targetVol
                    farR = (filteredR * (1f - reverbWet) + revOutR * reverbWet) * targetVol
                }

                // Wide decorrelated warm pink+brown noise bed for spatial de-anchoring
                val noiseL = curPinkL * 0.28f + curBrownL * 0.12f
                val noiseR = curPinkR * 0.28f + curBrownR * 0.12f

                sampleL = bL + noiseL + farL
                sampleR = bR + noiseR + farR

                // Gentle 14-second breathing swell (±8%)
                t2LfoPhase = advancePhase(t2LfoPhase, 1.0 / 14.0)
                val swell = 1.0f + 0.08f * sin(t2LfoPhase).toFloat()
                sampleL *= swell
                sampleR *= swell
            }
            3 -> {
                // Theme 3: 辽阔 (Vastness & Cosmic Awe)
                val carrier = 110.0
                val diff = 6.0

                t3PhaseL = advancePhase(t3PhaseL, carrier)
                t3PhaseR = advancePhase(t3PhaseR, carrier + diff)

                // Keep 6 Hz Theta carrier and 40 Hz sub-bass strictly DRY and centered
                // Eliminates comb-filter +5.7dB left-ear bass lopsidedness and preserves pure binaural phase
                val dryBeatL = sin(t3PhaseL).toFloat() * 0.17f * beatGain
                val dryBeatR = sin(t3PhaseR).toFloat() * 0.17f * beatGain

                val subFadeLimit = (sampleRate * 4.0).toLong()
                if (t3SubFadeSamples < subFadeLimit) {
                    t3SubFadeSamples++
                }
                val subFade = t3SubFadeSamples.toFloat() / subFadeLimit.toFloat()
                t3SubPhase = advancePhase(t3SubPhase, 40.0)
                val subBass = sin(t3SubPhase).toFloat() * 0.12f * subFade * beatGain

                // Ultra-slow 8-minute Shepard harmonic shimmer, low-pass warmed so it feels vast and serene rather than tense
                val periodSeconds = 480.0
                val p = (elapsedSeconds / periodSeconds) % 1.0
                var shepardSum = 0f
                val fMin = 55.0
                val fMax = fMin * 2.0.pow(6.0)

                for (k in 0..5) {
                    val x = ((k.toDouble() + p) / 6.0) % 1.0
                    val freq = fMin * (fMax / fMin).pow(x)
                    shepardPhases[k] = advancePhase(shepardPhases[k], freq)

                    val sigma = 0.16
                    val weight = exp(-(x - 0.42).pow(2.0) / (2.0 * sigma * sigma)).toFloat()
                    shepardSum += sin(shepardPhases[k]).toFloat() * weight
                }

                val warmShepard = svf3Shepard.processLowPass(shepardSum * 0.075f * beatGain, 720f, sampleRate.toFloat())

                // Deep cosmic horizon air bed with slow 22s breath
                t3SwellPhase = advancePhase(t3SwellPhase, 1.0 / 22.0)
                val horizonBreath = 0.88f + 0.12f * sin(t3SwellPhase).toFloat()
                val spaceBedL = (curBrownL * 0.18f + curPinkL * 0.16f) * horizonBreath
                val spaceBedR = (curBrownR * 0.18f + curPinkR * 0.16f) * horizonBreath

                // Only feed the Shepard shimmer + subtle air shimmer into the decorrelated stereo reverb
                val wetL = reverb3Left.process(warmShepard + curPinkL * 0.05f)
                val wetR = reverb3Right.process(warmShepard + curPinkR * 0.05f)

                sampleL = dryBeatL + subBass + spaceBedL + warmShepard * 0.45f + wetL * 0.55f
                sampleR = dryBeatR + subBass + spaceBedR + warmShepard * 0.45f + wetR * 0.55f
            }
            4 -> {
                // Theme 4: 心流 (Deep Writing Flow - 8 Hz Alpha tucked seamlessly inside genuine Brown Noise)
                val carrier = 120.0
                val diff = 8.0

                t4PhaseL = advancePhase(t4PhaseL, carrier)
                t4PhaseR = advancePhase(t4PhaseR, carrier + diff)

                // Genuine dual-channel warm brown noise blanket with gentle natural stereo width
                val brownCenter = (curBrownL + curBrownR) * 0.5f
                val bedL = (brownCenter * 0.65f + curBrownL * 0.35f) * 0.44f + curPinkL * 0.08f
                val bedR = (brownCenter * 0.65f + curBrownR * 0.35f) * 0.44f + curPinkR * 0.08f

                // Subtle 8 Hz Alpha carrier sits comfortably beneath the brown noise bed for hours of fatigue-free focus
                val alphaL = sin(t4PhaseL).toFloat() * 0.12f * beatGain
                val alphaR = sin(t4PhaseR).toFloat() * 0.12f * beatGain

                sampleL = alphaL + bedL
                sampleR = alphaR + bedR
            }
            5 -> {
                // Theme 5: 意象流 (Hypnagogic Free-Association)
                val targetDiffA = 5.5
                val targetDiffB = 5.2

                val diffA = when {
                    elapsedSeconds < 300.0 -> lerp(8.0, targetDiffA, elapsedSeconds / 300.0)
                    elapsedSeconds < 2100.0 -> targetDiffA
                    else -> lerp(targetDiffA, 7.0, ((elapsedSeconds - 2100.0) / 300.0).coerceIn(0.0, 1.0))
                }

                val diffB = when {
                    elapsedSeconds < 300.0 -> lerp(8.0, targetDiffB, elapsedSeconds / 300.0)
                    elapsedSeconds < 2100.0 -> targetDiffB
                    else -> lerp(targetDiffB, 7.0, ((elapsedSeconds - 2100.0) / 300.0).coerceIn(0.0, 1.0))
                }

                t5PhaseL = advancePhase(t5PhaseL, 100.0)
                t5PhaseR = advancePhase(t5PhaseR, 100.0 + diffA)
                t5PhaseL2 = advancePhase(t5PhaseL2, 103.0)
                t5PhaseR2 = advancePhase(t5PhaseR2, 103.0 + diffB)

                // Balanced dual-carrier ratio (0.14 + 0.06) produces a silky 3 Hz floating wave without clipping or harsh pumping
                val groupAL = sin(t5PhaseL).toFloat() * 0.14f * beatGain
                val groupAR = sin(t5PhaseR).toFloat() * 0.14f * beatGain
                val groupBL = sin(t5PhaseL2).toFloat() * 0.06f * beatGain
                val groupBR = sin(t5PhaseR2).toFloat() * 0.06f * beatGain

                // Slowly drifting twilight stereo noise bed (23s gentle cross-pan)
                t5DriftPhase = advancePhase(t5DriftPhase, 1.0 / 23.0)
                val pan = 0.5f + 0.2f * sin(t5DriftPhase).toFloat()
                val rawL = curPinkL * 0.26f + curBrownL * 0.14f
                val rawR = curPinkR * 0.26f + curBrownR * 0.14f
                val bedL = rawL * pan + rawR * (1f - pan)
                val bedR = rawR * pan + rawL * (1f - pan)

                sampleL = groupAL + groupBL + bedL
                sampleR = groupAR + groupBR + bedR
            }
            6 -> {
                // Theme 6: 清明梦 (Overnight Sleep + REM Targeted Lucidity Reactivation)
                val t20 = 20.0 * 60.0
                val t40 = 40.0 * 60.0
                val alarmStartA = alarmTimeA.toDouble() * 3600.0
                val alarmEndA = alarmStartA + 15.0 * 60.0
                val alarmStartB = alarmTimeB.toDouble() * 3600.0
                val alarmEndB = alarmStartB + 15.0 * 60.0

                var activeDiff = 2.0
                var sleepEnvelope = 0f
                var remEnvelope = 0f
                var isAlarmPhase = false
                val remBasePeak = (calibrationVolume * 0.55f).coerceIn(0.0f, 0.65f)
                var currentRemPeak = remBasePeak

                when {
                    elapsedSeconds < t20 -> {
                        activeDiff = lerp(9.0, 2.0, elapsedSeconds / t20)
                        sleepEnvelope = 1.0f
                    }
                    elapsedSeconds < t40 -> {
                        activeDiff = 2.0
                        sleepEnvelope = 1.0f - smoothStep(((elapsedSeconds - t20) / (20.0 * 60.0)).toFloat())
                    }
                    elapsedSeconds >= alarmStartA && elapsedSeconds < alarmEndA -> {
                        activeDiff = 5.5
                        isAlarmPhase = true
                        currentRemPeak = remBasePeak
                        val elapsedAlarm = elapsedSeconds - alarmStartA
                        remEnvelope = when {
                            elapsedAlarm < 15.0 -> smoothStep((elapsedAlarm / 15.0).toFloat()) * currentRemPeak
                            elapsedAlarm < 600.0 -> currentRemPeak
                            elapsedAlarm < 780.0 -> {
                                val t = smoothStep(((elapsedAlarm - 600.0) / 180.0).toFloat())
                                currentRemPeak * (1f - t)
                            }
                            else -> 0f
                        }
                    }
                    elapsedSeconds >= alarmStartB && elapsedSeconds < alarmEndB -> {
                        activeDiff = 5.5
                        isAlarmPhase = true
                        currentRemPeak = (remBasePeak * 1.18f).coerceAtMost(0.75f)
                        val elapsedAlarm = elapsedSeconds - alarmStartB
                        remEnvelope = when {
                            elapsedAlarm < 15.0 -> smoothStep((elapsedAlarm / 15.0).toFloat()) * currentRemPeak
                            elapsedAlarm < 600.0 -> currentRemPeak
                            elapsedAlarm < 780.0 -> {
                                val t = smoothStep(((elapsedAlarm - 600.0) / 180.0).toFloat())
                                currentRemPeak * (1f - t)
                            }
                            else -> 0f
                        }
                    }
                }

                if (sleepEnvelope > 0.0001f) {
                    t6PhaseL = advancePhase(t6PhaseL, 100.0)
                    t6PhaseR = advancePhase(t6PhaseR, 100.0 + activeDiff)

                    // Gentle Delta sleep induction carrier tucked inside warm stereo sleep noise
                    val carrierScale = (0.35f + calibrationVolume * 0.65f).coerceIn(0.0f, 1.0f)
                    val bL = sin(t6PhaseL).toFloat() * 0.16f * carrierScale
                    val bR = sin(t6PhaseR).toFloat() * 0.16f * carrierScale
                    val bedL = curPinkL * 0.24f + curBrownL * 0.16f
                    val bedR = curPinkR * 0.24f + curBrownR * 0.16f

                    sampleL = (bL + bedL) * sleepEnvelope
                    sampleR = (bR + bedR) * sleepEnvelope
                    theme6PromptIntervalSamplesLeft = 0L
                    theme6PromptSamplesLeft = 0L
                } else if (isAlarmPhase && remEnvelope > 0.0001f) {
                    t6PhaseL = advancePhase(t6PhaseL, 110.0)
                    t6PhaseR = advancePhase(t6PhaseR, 110.0 + activeDiff)

                    // Whisper-soft 5.5 Hz REM Theta carrier
                    sampleL = sin(t6PhaseL).toFloat() * 0.32f * remEnvelope
                    sampleR = sin(t6PhaseR).toFloat() * 0.32f * remEnvelope

                    // Soft 3-note harmonic bell reality-check cue (660 -> 550 -> 440 Hz) every 45s
                    if (promptEnabled) {
                        if (theme6PromptIntervalSamplesLeft <= 0L) {
                            theme6PromptIntervalSamplesLeft = (sampleRate * 45.0).toLong()
                            theme6PromptSamplesLeft = (sampleRate * 2.7).toLong()
                            theme6PromptPhase = 0.0
                            theme6PromptHarmPhase = 0.0
                        }
                        theme6PromptIntervalSamplesLeft--

                        if (theme6PromptSamplesLeft > 0L) {
                            val totalPromptSamples = (sampleRate * 2.7).toLong()
                            val toneLength = (sampleRate * 0.9).toLong()
                            val elapsedSamples = totalPromptSamples - theme6PromptSamplesLeft
                            val inToneSamples = elapsedSamples % toneLength
                            val toneIdx = elapsedSamples / toneLength
                            val freq = when (toneIdx) {
                                0L -> 528.0
                                1L -> 440.0
                                else -> 396.0
                            }

                            theme6PromptPhase = advancePhase(theme6PromptPhase, freq)
                            theme6PromptHarmPhase = advancePhase(theme6PromptHarmPhase, freq * 2.0)

                            val env = raisedCosineBell(inToneSamples, toneLength)
                            val bell = (sin(theme6PromptPhase).toFloat() * 0.85f +
                                sin(theme6PromptHarmPhase).toFloat() * 0.15f) * env * (remEnvelope * 0.55f)
                            sampleL += bell
                            sampleR += bell
                            theme6PromptSamplesLeft--
                        }
                    }
                } else {
                    theme6PromptIntervalSamplesLeft = 0L
                    theme6PromptSamplesLeft = 0L
                }
            }
        }

        outThemeL = sampleL
        outThemeR = sampleR
    }

    private fun advancePhase(phase: Double, freqHz: Double): Double {
        var next = phase + (2.0 * PI * freqHz) / sampleRate
        if (next >= 2.0 * PI) next -= 2.0 * PI
        return next
    }

    private fun lerp(start: Double, end: Double, fraction: Double): Double {
        return start + (end - start) * fraction
    }

    private fun smoothStep(x: Float): Float {
        val t = x.coerceIn(0.0f, 1.0f)
        return t * t * (3.0f - 2.0f * t)
    }

    private fun raisedCosineBell(pos: Long, length: Long): Float {
        if (length <= 0L) return 0f
        val phase = (pos.toDouble() / length.toDouble()).coerceIn(0.0, 1.0)
        return (0.5 * (1.0 - cos(2.0 * PI * phase))).toFloat()
    }

    private fun softKneeLimit(x: Float): Float {
        val ax = abs(x)
        if (ax <= 0.80f) return x
        val excess = ax - 0.80f
        val compressed = 0.80f + 0.18f * (excess / (0.18f + excess))
        return if (x >= 0f) compressed else -compressed
    }
}

// Warm stereo-capable noise generator providing both smooth low-passed Pink Noise and true integrated Brown Noise
class WarmNoiseGenerator(private val seed: Long) {
    private var random = Random(seed)
    private var b0 = 0f
    private var b1 = 0f
    private var b2 = 0f
    private var b3 = 0f
    private var b4 = 0f
    private var b5 = 0f
    private var b6 = 0f
    private var pinkLp = 0f

    private var lastBrown = 0f
    private var brownLp = 0f

    var warmPink: Float = 0f
        private set
    var warmBrown: Float = 0f
        private set

    fun reset() {
        random = Random(seed)
        b0 = 0f
        b1 = 0f
        b2 = 0f
        b3 = 0f
        b4 = 0f
        b5 = 0f
        b6 = 0f
        pinkLp = 0f
        lastBrown = 0f
        brownLp = 0f
        warmPink = 0f
        warmBrown = 0f
    }

    fun step() {
        val white = random.nextFloat() * 2.0f - 1.0f

        // Paul Kellet Pink Noise IIR filter
        b0 = 0.99886f * b0 + white * 0.0555179f
        b1 = 0.99332f * b1 + white * 0.0750759f
        b2 = 0.96900f * b2 + white * 0.1538520f
        b3 = 0.86650f * b3 + white * 0.3104856f
        b4 = 0.55000f * b4 + white * 0.5329522f
        b5 = -0.7616f * b5 - white * 0.0168980f
        val rawPink = (b0 + b1 + b2 + b3 + b4 + b5 + b6 + white * 0.5362f) * 0.11f
        b6 = white * 0.115926f

        // Smooth ~2.6 kHz low-pass removes digital >6 kHz hiss while preserving airy spatial cues
        pinkLp += 0.30f * (rawPink - pinkLp)
        warmPink = pinkLp

        // True leaky-integrator Brown Noise (matches SoundSynthesizer warmth)
        lastBrown = (lastBrown + 0.02f * white) / 1.02f
        val rawBrown = lastBrown * 3.2f
        brownLp += 0.16f * (rawBrown - brownLp)
        warmBrown = brownLp
    }
}

// Damped Schroeder Reverb (4 damped comb filters in parallel, 2 all-pass in series)
class SchroederReverb(
    private val combDelays: IntArray = intArrayOf(1116, 1356, 1422, 1656),
    private val allPassDelays: IntArray = intArrayOf(225, 341),
    private val combFeedback: Float = 0.86f,
    private val damp: Float = 0.30f
) {
    private val combFilters = combDelays.map { CombFilter(it, combFeedback, damp) }
    private val allPassFilters = allPassDelays.map { AllPassFilter(it, 0.5f) }

    fun reset() {
        for (c in combFilters) c.reset()
        for (a in allPassFilters) a.reset()
    }

    fun process(input: Float): Float {
        var combOutput = 0f
        val numCombs = combFilters.size
        for (i in 0 until numCombs) {
            combOutput += combFilters[i].process(input)
        }
        combOutput *= 0.25f

        var out = combOutput
        val numAps = allPassFilters.size
        for (i in 0 until numAps) {
            out = allPassFilters[i].process(out)
        }
        return out
    }
}

class CombFilter(val delaySamples: Int, var feedback: Float, var damp: Float = 0.30f) {
    private val buffer = FloatArray(delaySamples)
    private var writeIdx = 0
    private var filterStore = 0f

    fun reset() {
        buffer.fill(0f)
        writeIdx = 0
        filterStore = 0f
    }

    fun process(input: Float): Float {
        val output = buffer[writeIdx]
        filterStore = output * (1f - damp) + filterStore * damp
        val newValue = input + filterStore * feedback
        buffer[writeIdx] = newValue
        writeIdx = (writeIdx + 1) % delaySamples
        return output
    }
}

class AllPassFilter(val delaySamples: Int, var feedback: Float) {
    private val buffer = FloatArray(delaySamples)
    private var writeIdx = 0

    fun reset() {
        buffer.fill(0f)
        writeIdx = 0
    }

    fun process(input: Float): Float {
        val output = buffer[writeIdx]
        val newValue = input + output * feedback
        buffer[writeIdx] = newValue
        writeIdx = (writeIdx + 1) % delaySamples
        return output - feedback * newValue
    }
}

// State Variable Filter (Chamberlin SVF)
class StateVariableFilter {
    private var low = 0f
    private var band = 0f

    fun reset() {
        low = 0f
        band = 0f
    }

    fun processLowPass(input: Float, cutoffHz: Float, sampleRate: Float, q: Float = 0.707f): Float {
        val f = (Math.PI * cutoffHz / sampleRate).toFloat().coerceIn(0.01f, 0.99f)
        val qInv = 1.0f / q
        val hp = input - low - qInv * band
        band += f * hp
        low += f * band
        return low
    }
}
