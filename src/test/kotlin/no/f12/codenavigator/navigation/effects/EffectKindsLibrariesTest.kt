package no.f12.codenavigator.navigation.effects

import no.f12.codenavigator.navigation.relations.callgraph.MethodRef
import no.f12.codenavigator.navigation.types.ClassName
import kotlin.test.Test
import kotlin.test.assertEquals

class EffectKindsLibrariesTest {

    private fun kind(owner: String, method: String) = EffectKinds.builtIn().match(MethodRef(ClassName(owner), method))?.name

    @Test
    fun `a call with default arguments is the call`() {
        assertEquals("HTTP", kind("io.ktor.client.request.forms.FormBuildersKt", "submitForm\$default"))
    }

    @Test
    fun `an oauth request send is http`() {
        assertEquals("HTTP", kind("com.nimbusds.oauth2.sdk.http.HTTPRequest", "send"))
    }

    @Test
    fun `cloud SDK calls are remote calls`() {
        assertEquals("Remote call", kind("com.azure.security.keyvault.keys.cryptography.CryptographyClient", "signData"))
        assertEquals("Remote call", kind("com.azure.core.credential.TokenCredential", "getTokenSync"))
        assertEquals("Remote call", kind("com.azure.identity.DefaultAzureCredential", "getToken"))
    }

    @Test
    fun `sftp is a file transfer`() {
        assertEquals("File transfer", kind("org.apache.sshd.sftp.client.SftpClient", "write"))
    }

    private fun assertKinds(vararg expected: Pair<String, String?>) {
        val all = EffectKinds.builtIn(includeReads = true)
        assertEquals(expected.toList(), expected.map { (call, _) -> call to all.match(MethodRef(ClassName(call.substringBeforeLast('.')), call.substringAfterLast('.')))?.name })
    }

    @Test
    fun `redis commands write or read, with Jedis' and Lettuce's spelling`() = assertKinds(
        "redis.clients.jedis.RedisClient.set" to "DB write",
        "redis.clients.jedis.RedisClient.eval" to "DB write",
        "redis.clients.jedis.RedisClient.getDel" to "DB write",
        "redis.clients.jedis.JedisPooled.hgetAll" to "DB read",
        "redis.clients.jedis.RedisClient.ttl" to "DB read",
        "redis.clients.jedis.RedisClient.publish" to "Event",
        "io.lettuce.core.api.sync.RedisCommands.hincrby" to "DB write",
        "io.lettuce.core.api.async.RedisAsyncCommands.hgetall" to "DB read",
        "org.springframework.data.redis.core.ValueOperations.set" to "DB write",
        "org.springframework.data.redis.core.RedisTemplate.setKeySerializer" to null,
        "redis.clients.jedis.params.SetParams.get" to null,
        "redis.clients.jedis.JedisPool.getResource" to null,
        "redis.clients.jedis.RedisClient.builder" to null,
    )

    @Test
    fun `document stores and other databases`() = assertKinds(
        "com.mongodb.client.MongoCollection.insertOne" to "DB write",
        "com.mongodb.kotlin.client.coroutine.MongoCollection.findOneAndUpdate" to "DB write",
        "com.mongodb.client.MongoCollection.find" to "DB read",
        "com.azure.cosmos.CosmosContainer.upsertItem" to "DB write",
        "co.elastic.clients.elasticsearch.ElasticsearchClient.search" to "DB read",
        "com.datastax.oss.driver.api.core.CqlSession.execute" to "DB write",
        "org.springframework.data.jpa.repository.JpaRepository.saveAndFlush" to "DB write",
        "org.springframework.data.mongodb.core.MongoTemplate.updateFirst" to "DB write",
        "org.springframework.data.mongodb.core.query.Update.update" to null,
        "org.hibernate.Session.persist" to "DB write",
        "org.hibernate.query.Query.executeUpdate" to "DB write",
        "org.hibernate.Transaction.commit" to "DB commit",
        "jakarta.persistence.Query.executeUpdate" to "DB write",
        "jakarta.persistence.EntityTransaction.rollback" to "DB rollback",
        "io.r2dbc.spi.Connection.commitTransaction" to "DB commit",
        "kotliquery.Query.getAsUpdate" to "DB write",
        "io.vertx.sqlclient.PreparedQuery.execute" to "DB write",
    )

    @Test
    fun `more http clients`() = assertKinds(
        "org.apache.hc.client5.http.impl.classic.CloseableHttpClient.execute" to "HTTP",
        "org.apache.http.impl.client.CloseableHttpClient.execute" to "HTTP",
        "jakarta.ws.rs.client.Invocation\$Builder.post" to "HTTP",
        "java.net.HttpURLConnection.getInputStream" to "HTTP",
        "java.net.URL.openStream" to null,
        "retrofit2.Call.execute" to "HTTP",
        "org.apache.hc.client5.http.impl.classic.HttpClients.custom" to null,
    )

    @Test
    fun `messages, mail, rpc and directories`() = assertKinds(
        "com.azure.messaging.eventgrid.EventGridPublisherClient.sendEvent" to "Event",
        "com.azure.storage.queue.QueueClient.sendMessage" to "Event",
        "com.rabbitmq.client.Channel.basicPublish" to "Event",
        "jakarta.jms.MessageProducer.send" to "Event",
        "org.springframework.amqp.rabbit.core.RabbitTemplate.convertAndSend" to "Event",
        "io.nats.client.JetStream.publishAsync" to "Event",
        "jakarta.mail.Transport.send" to "Mail",
        "org.springframework.mail.javamail.JavaMailSender.send" to "Mail",
        "io.grpc.stub.ClientCalls.blockingUnaryCall" to "Remote call",
        "io.grpc.kotlin.ClientCalls.unaryRpc" to "Remote call",
        "javax.naming.directory.DirContext.search" to "Remote call",
        "javax.naming.ldap.LdapName.getRdns" to null,
        "com.azure.messaging.eventgrid.EventGridPublisherClientBuilder.buildClient" to null,
    )

    @Test
    fun `a library is either covered by a rule or listed as having none`() {
        val owners = EffectKinds.builtIn(includeReads = true).kinds.flatMap { it.matchers }.map { it.ownerPrefix }
        assertEquals(emptyList(), LibrariesWithoutRule.PREFIXES.keys.filter { lib -> owners.any { it.startsWith(lib) || lib.startsWith(it) } })
    }
}
