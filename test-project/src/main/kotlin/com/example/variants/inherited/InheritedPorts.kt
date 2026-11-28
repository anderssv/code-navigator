package com.example.variants.inherited

// Impl : AbstractBase : Port, called through the port.
interface Port {
    fun op(): Int
}

abstract class AbstractBase : Port

class Impl : AbstractBase() {
    override fun op(): Int = 1
}

class PortUser(private val port: Port) {
    fun use(): Int = port.op()
}

// A sub-interface: the call names SubPort, the method is declared on Port.
interface SubPort : Port

class SubPortUser(private val port: SubPort) {
    fun use(): Int = port.op()
}
