/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.data.network

import com.google.common.truth.Truth.assertThat
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import javax.net.ssl.SSLPeerUnverifiedException
import okhttp3.CertificatePinner
import okhttp3.internal.tls.CertificateChainCleaner
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * Checks the app's real pins for plexus.techlore.tech against real Let's Encrypt chains.
 *
 * OkHttp pins against the cleaned chain, which on Android ends at the first certificate the
 * device trusts. Which root that is depends on the device's trust store, so every chain is
 * cleaned here once per trust store before it is checked.
 */
class PlexusCertificatePinTest {

    private val host = "plexus.techlore.tech"
    private val pinner = OkHttpClientModule.certificatePinner()

    private val rootX1 = certificates("isrg-root-x1.pem").single()
    private val rootX2 = certificates("isrg-root-x2.pem").single()
    private val rootYE = certificates("isrg-root-ye.pem").single()
    private val rootYR = certificates("isrg-root-yr.pem").single()

    // Trust stores: Android 7.1.1 to 13 know ISRG Root X1, Android 14 adds ISRG Root X2.
    // Generation Y roots (YE, YR) are not in any trust store yet.
    private val android7To13 = arrayOf(rootX1)
    private val android14AndLater = arrayOf(rootX1, rootX2)
    private val withGenerationY = arrayOf(rootX1, rootX2, rootYE, rootYR)

    // Served by plexus.techlore.tech on 2026-12-04: leaf, YE1, Root YE by X2, X2 by X1.
    private val ecdsaChain = certificates("plexus-ecdsa-chain.pem")

    // Previous Plexus certificate (RSA, YR1, from the CT log) with Let's Encrypt's default
    // chain: leaf, YR1, Root YR by X1.
    private val rsaChain = certificates("plexus-rsa-chain.pem")

    // Plexus certificate of 2026-05-28 (ECDSA, E8, from the CT log) with the two chains Let's
    // Encrypt offered for it: the default one through E8 by X1, and the short one through E8 by
    // X2. Neither passes a Generation Y root, so only the X roots can match them.
    private val genXEcdsaChain = certificates("plexus-gen-x-ecdsa-chain.pem")
    private val genXEcdsaOnlyChain = certificates("plexus-gen-x-ecdsa-only-chain.pem")

    @Test
    fun ecdsaChainCleanedOnAndroid14IsTheChainFromTheDeviceLog() {
        assertThat(clean(ecdsaChain, android14AndLater).map(CertificatePinner::pin))
            .containsExactly(
                "sha256/JhQ3NtEJfBMeKkAnDraOLQHCZP1m/JWtCO0G54/mybY=",
                "sha256/brzvtCELCIZUo4sD/qPX0ccRtPsd3DY6RfmxpOU9oB4=",
                "sha256/sCkq5UWXjg+7mKu9lMhhYF5bGLsy7VI/UNW3tccdR7w=",
                "sha256/diGVwiVYbubAI3RW4hB9xU8e/CH2GnkuvVFZE8zmgzI="
            )
            .inOrder()
    }

    @Test
    fun ecdsaChainPassesOnAndroid7To13() {
        pinner.check(host, clean(ecdsaChain, android7To13))
    }

    @Test
    fun ecdsaChainPassesOnAndroid14AndLater() {
        pinner.check(host, clean(ecdsaChain, android14AndLater))
    }

    @Test
    fun ecdsaChainPassesOnceRootYeIsTrusted() {
        pinner.check(host, clean(ecdsaChain, withGenerationY))
    }

    @Test
    fun rsaChainPassesOnAndroid7To13() {
        pinner.check(host, clean(rsaChain, android7To13))
    }

    @Test
    fun rsaChainPassesOnAndroid14AndLater() {
        pinner.check(host, clean(rsaChain, android14AndLater))
    }

    @Test
    fun rsaChainPassesOnceRootYrIsTrusted() {
        pinner.check(host, clean(rsaChain, withGenerationY))
    }

    @Test
    fun genXEcdsaChainPassesOnAndroid14AndLater() {
        pinner.check(host, clean(genXEcdsaChain, android14AndLater))
    }

    @Test
    fun genXEcdsaOnlyChainPassesOnAndroid14AndLater() {
        pinner.check(host, clean(genXEcdsaOnlyChain, android14AndLater))
    }

    @Test
    fun chainFromAUserInstalledCaIsRejected() {
        val userCa = certificates("user-ca-root.pem").single()
        val chain = clean(certificates("user-ca-chain.pem"), arrayOf(*withGenerationY, userCa))

        assertThrows(SSLPeerUnverifiedException::class.java) {
            pinner.check(host, chain)
        }
    }

    private fun clean(
        chain: List<X509Certificate>,
        trustStore: Array<X509Certificate>
    ): List<X509Certificate> = CertificateChainCleaner.get(*trustStore)
        .clean(chain, host)
        .map { it as X509Certificate }

    private fun certificates(name: String): List<X509Certificate> =
        javaClass.getResourceAsStream("/certificates/$name")!!.use { stream ->
            CertificateFactory.getInstance("X.509")
                .generateCertificates(stream)
                .map { it as X509Certificate }
        }
}
