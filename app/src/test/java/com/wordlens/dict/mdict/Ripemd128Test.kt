package com.wordlens.dict.mdict

import org.junit.Assert.assertEquals
import org.junit.Test

class Ripemd128Test {

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    @Test
    fun testStandardVectors() {
        assertEquals("cdf26213a150dc3ecb610f18f6b38b46", Ripemd128.hash("".toByteArray()).toHex())
        assertEquals("86be7afa339d0fc7cfc785e72f578d33", Ripemd128.hash("a".toByteArray()).toHex())
        assertEquals("c14a12199c66e4ba84636b0f69144c77", Ripemd128.hash("abc".toByteArray()).toHex())
    }
}
