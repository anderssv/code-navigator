package com.example.variants.safedelete

open class SharedBase {
    fun shared(): Int = 1
}

class SharedSub : SharedBase()

class SharedUser {
    fun use(): Int = SharedSub().shared()
}
