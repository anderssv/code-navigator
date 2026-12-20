package no.f12.codenavigator.navigation.effects

import no.f12.codenavigator.navigation.relations.callgraph.MethodRef
import java.io.File

/** A kind of side effect and the library calls that are one: owner class prefix (or exact class) and method names. */
data class EffectKind(val name: String, val matchers: List<Matcher>, val globs: List<String> = emptyList()) {

    /** [ownerPrefix] matches dotted class names by prefix; [methods] by name, or by prefix when ending in `*`. */
    data class Matcher(val ownerPrefix: String, val methods: List<String>) {
        /** `submitForm$default` is a call of `submitForm` with its default arguments. */
        fun matches(call: MethodRef): Boolean = call.className.value.startsWith(ownerPrefix) && call.methodName.removeSuffix("\$default").let { name ->
            methods.any { m -> if (m.endsWith("*")) name.startsWith(m.dropLast(1)) else name == m }
        }
    }

    fun matches(call: MethodRef): Boolean =
        matchers.any { it.matches(call) } || globs.any { no.f12.codenavigator.navigation.dsm.RingsConfig.matchesGlob(call.qualifiedName, it) }
}

class EffectKinds(val kinds: List<EffectKind>) {

    fun match(call: MethodRef): EffectKind? = kinds.firstOrNull { it.matches(call) }

    /** Whether the project's own globs name something in [packagePrefix]. */
    fun declares(packagePrefix: String): Boolean = kinds.any { kind -> kind.globs.any { it.startsWith(packagePrefix) } }

    companion object {
        private fun m(owner: String, vararg methods: String) = EffectKind.Matcher(owner, methods.toList())

        private val DB_WRITE = EffectKind("DB write", listOf(
            m("java.sql.", "execute", "executeUpdate", "executeLargeUpdate", "executeBatch", "executeLargeBatch"),
            m("org.jetbrains.exposed.", "insert", "insertAndGetId", "insertIgnore", "update", "deleteWhere", "deleteAll", "deleteIgnoreWhere", "upsert", "batchInsert", "batchUpsert", "replace", "batchReplace"),
            m("jakarta.persistence.EntityManager", "persist", "merge", "remove"),
            m("javax.persistence.EntityManager", "persist", "merge", "remove"),
            m("org.springframework.jdbc.core.", "update", "batchUpdate", "execute"),
            m("org.jooq.Insert", "execute"), m("org.jooq.Update", "execute"), m("org.jooq.Delete", "execute"), m("org.jooq.Merge", "execute"),
        ) + LibraryEffectRules.DB_WRITE)
        private val DB_READ = EffectKind("DB read", listOf(
            m("java.sql.", "executeQuery"),
            m("org.jetbrains.exposed.", "select", "selectAll", "selectBatched"),
            m("jakarta.persistence.EntityManager", "find", "createQuery", "createNativeQuery"),
            m("javax.persistence.EntityManager", "find", "createQuery", "createNativeQuery"),
            m("org.springframework.jdbc.core.", "query*"),
        ) + LibraryEffectRules.DB_READ)
        private val DB_COMMIT = EffectKind("DB commit", listOf(
            m("java.sql.Connection", "commit"),
            m("org.jetbrains.exposed.", "commit"),
        ) + LibraryEffectRules.DB_COMMIT)
        private val DB_ROLLBACK = EffectKind("DB rollback", listOf(
            m("java.sql.Connection", "rollback"),
            m("org.jetbrains.exposed.", "rollback"),
        ) + LibraryEffectRules.DB_ROLLBACK)
        private val HTTP = EffectKind("HTTP", listOf(
            m("java.net.http.HttpClient", "send", "sendAsync"),
            m("io.ktor.client.", "request", "get", "post", "put", "delete", "patch", "head", "options", "submitForm", "submitFormWithBinaryData", "execute"),
            m("okhttp3.Call", "execute", "enqueue"),
            m("com.nimbusds.oauth2.sdk.http.HTTPRequest", "send"),
            m("org.springframework.web.client.RestTemplate", "exchange", "execute", "getFor*", "postFor*", "put", "patchFor*", "delete"),
            m("org.springframework.web.client.RestClient", "retrieve", "exchange"),
            m("org.springframework.web.reactive.function.client.", "retrieve", "exchangeTo*"),
        ) + LibraryEffectRules.HTTP)
        private val REMOTE = EffectKind("Remote call", listOf(
            m("com.azure.security.keyvault.", "sign*", "verify*", "encrypt*", "decrypt*", "wrapKey*", "unwrapKey*", "getKey*", "getSecret*", "setSecret*", "getCertificate*"),
            m("com.azure.storage.", "upload*", "delete*", "download*", "listBlobs*", "setMetadata*", "create*"),
            m("com.azure.core.credential.TokenCredential", "getToken*"),
            m("com.azure.identity.", "getToken*"),
            m("software.amazon.awssdk.services.", "putObject*", "getObject*", "deleteObject*", "sendMessage*", "publish*", "invoke*", "putItem", "getItem", "updateItem", "deleteItem", "query", "scan"),
        ) + LibraryEffectRules.REMOTE)
        private val FILE_TRANSFER = EffectKind("File transfer", listOf(
            m("org.apache.sshd.sftp.client.", "write", "put", "open", "remove", "rename", "mkdir", "get"),
            m("org.apache.sshd.client.", "connect"),
            m("com.jcraft.jsch.ChannelSftp", "put", "get", "rm", "mkdir", "rename"),
            m("net.schmizz.sshj.sftp.SFTPClient", "put", "get", "rm", "mkdir", "rename"),
            m("org.apache.commons.net.ftp.FTPClient", "store*", "retrieve*", "delete*", "makeDirectory"),
        ))
        private val EVENT = EffectKind("Event", listOf(
            m("org.apache.kafka.clients.producer.", "send"),
            m("org.springframework.context.ApplicationEventPublisher", "publishEvent"),
            m("org.springframework.kafka.core.KafkaTemplate", "send*"),
            m("com.azure.messaging.servicebus.", "send*", "scheduleMessage*"),
            m("com.azure.messaging.eventhubs.", "send*"),
        ) + LibraryEffectRules.EVENT)

        private val MAIL = EffectKind("Mail", LibraryEffectRules.MAIL)

        /**
         * The project's own effects from `cnav-config.json`: `"effects": {"Signing": ["*.SignatureService.sign"]}`,
         * globs on `Class.method` as in the `rings` section.
         */
        fun fromConfig(projectDir: File): EffectKinds {
            val file = no.f12.codenavigator.config.CnavConfig.locate(projectDir) ?: return EffectKinds(emptyList())
            val effects = no.f12.codenavigator.formatting.parseJsonObject(file.readText())["effects"] as? Map<*, *> ?: return EffectKinds(emptyList())
            return EffectKinds(effects.mapNotNull { (name, patterns) ->
                val globs = (patterns as? List<*>)?.filterIsInstance<String>() ?: return@mapNotNull null
                EffectKind(name.toString(), emptyList(), globs)
            })
        }

        fun builtIn(includeReads: Boolean = false): EffectKinds =
            EffectKinds(listOfNotNull(DB_WRITE, DB_READ.takeIf { includeReads }, DB_COMMIT, DB_ROLLBACK, HTTP, REMOTE, FILE_TRANSFER, EVENT, MAIL))
    }
}
