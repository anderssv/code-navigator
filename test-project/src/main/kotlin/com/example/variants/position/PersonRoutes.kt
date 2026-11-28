package com.example.variants.position

class PersonPage {
    fun section(): Int = PersonUser().use()
}

class PersonRoutes {
    fun get(): Int = PersonPage().section()
}

class PersonHolder(val person: Person)
