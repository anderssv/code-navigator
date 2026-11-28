package com.example.variants.defaultargs

// As in user-registry: a private function with a default argument, called without it (through biometric$default).
fun normalize(picture: String): Int = biometric(picture)

private fun biometric(dataUri: String, algorithm: String = "S256"): Int = dataUri.length + algorithm.length

enum class Algorithm(val id: String) { S256("s256"), S512("s512") }

data class Proof(val gaiaId: String, val archiveId: String, val issuedAt: Long)
