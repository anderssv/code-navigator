package no.f12.codenavigator.navigation.impact

import no.f12.codenavigator.navigation.types.AnnotationName

/**
 * Method annotations that mean "called from outside the project" (a request, a schedule, a message, startup).
 * Narrower than the dead-code presets on purpose: those also hold annotations that only mean "a framework touches
 * this" (@Column, @JsonProperty, @Autowired), which would make every annotated method look like an entry point.
 */
object EntryPointAnnotations {

    data class Group(val name: String, val description: String, val annotations: Set<String>)

    private fun web(pkg: String, vararg names: String) = names.map { "$pkg.$it" }

    val GROUPS: List<Group> = listOf(
        Group(
            "spring", "web mappings, @Scheduled, @EventListener, @ExceptionHandler, Kafka/JMS/Rabbit/SQS listeners, @MessageMapping, @Bean, @PostConstruct",
            (web("org.springframework.web.bind.annotation", "GetMapping", "PostMapping", "PutMapping", "DeleteMapping", "PatchMapping", "RequestMapping", "ExceptionHandler") +
                listOf(
                    "org.springframework.scheduling.annotation.Scheduled",
                    "org.springframework.context.event.EventListener",
                    "org.springframework.transaction.event.TransactionalEventListener",
                    "org.springframework.kafka.annotation.KafkaListener",
                    "org.springframework.jms.annotation.JmsListener",
                    "org.springframework.amqp.rabbit.annotation.RabbitListener",
                    "io.awspring.cloud.sqs.annotation.SqsListener",
                    "org.springframework.messaging.handler.annotation.MessageMapping",
                    "org.springframework.context.annotation.Bean",
                    "jakarta.annotation.PostConstruct",
                    "javax.annotation.PostConstruct",
                )).toSet(),
        ),
        Group(
            "jaxrs", "@GET, @POST, @PUT, @DELETE, @PATCH, @HEAD, @OPTIONS",
            (web("jakarta.ws.rs", "GET", "POST", "PUT", "DELETE", "PATCH", "HEAD", "OPTIONS") +
                web("javax.ws.rs", "GET", "POST", "PUT", "DELETE", "PATCH", "HEAD", "OPTIONS")).toSet(),
        ),
        Group(
            "micronaut", "@Get, @Post, @Put, @Delete, @Patch, @Scheduled, @EventListener",
            (web("io.micronaut.http.annotation", "Get", "Post", "Put", "Delete", "Patch") +
                listOf("io.micronaut.scheduling.annotation.Scheduled", "io.micronaut.runtime.event.annotation.EventListener")).toSet(),
        ),
        Group(
            "quarkus", "@Scheduled, @ConsumeEvent, @Startup",
            setOf("io.quarkus.scheduler.Scheduled", "io.quarkus.vertx.ConsumeEvent", "io.quarkus.runtime.Startup"),
        ),
    )

    private val BY_NAME: Map<String, Group> = GROUPS.flatMap { g -> g.annotations.map { it to g } }.toMap()

    /** The first entry-point annotation on a method, as "spring @GetMapping". */
    fun match(annotations: Set<AnnotationName>): String? =
        annotations.firstNotNullOfOrNull { a -> BY_NAME[a.toString()]?.let { "${it.name} @${a.toString().substringAfterLast('.')}" } }

    /** What counts as an entry point, for the output: so a reader knows what was looked for, and what wasn't. */
    val RULES: List<String> = listOf("main functions") +
        GROUPS.map { "${it.name}: ${it.description}" } +
        listOf(
            "ktor: routes are listed as endpoints (verb, full path, and the authenticate/wrapper guards around them)",
            "prod methods nothing in the project calls, tests aside (reflection and other frameworks show up here, at their outermost method)",
        )
}
