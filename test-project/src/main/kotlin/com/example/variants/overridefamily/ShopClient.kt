package com.example.variants.overridefamily

interface ShopClient {
    fun getInfo(id: String): String
}

class ShopClientImpl : ShopClient {
    override fun getInfo(id: String): String = "impl:$id"
}

class ShopClientFake : ShopClient {
    override fun getInfo(id: String): String = "fake:$id"
}
