package com.example.variants.defaultargs

// As in another-project: a private function with a default argument, called without it (through signature$default).
fun normalize(picture: String): Int = signature(picture)

private fun signature(dataUri: String, algorithm: String = "S256"): Int = dataUri.length + algorithm.length

enum class Algorithm(val id: String) { S256("s256"), S512("s512") }

data class Proof(val appId: String, val archiveId: String, val issuedAt: Long)
