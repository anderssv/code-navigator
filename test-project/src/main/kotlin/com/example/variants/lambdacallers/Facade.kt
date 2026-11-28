package com.example.variants.lambdacallers

class UserFacade(private val runner: TransactionRunner, private val users: UserService) {
    fun createOrUpdate(): Int = runner.withNewTransaction { users.createUser() }
    fun update(): Int = runner.inTx { users.updateUser() }
    suspend fun save(): Int = runner.suspending { users.store() }
}

class SubmitService(private val users: UserService) {
    suspend fun submit(): Int {
        val first = users.store()
        return first + users.store()
    }
}

class SubmitRoute(private val service: SubmitService) {
    suspend fun handle(): Int = service.submit()
}
