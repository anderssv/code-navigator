package no.f12.codenavigator.navigation.effects

import no.f12.codenavigator.navigation.effects.EffectKind.Matcher

/**
 * Calls as a project writes them, per library. The libraries come from the OpenTelemetry Java agent's list
 * (docs/instrumentation-list.yaml), but not its hooks: those sit where the agent can attach (a client's constructor,
 * a builder, an internal handler), which is often not a call in the project. What has no rule here is named in
 * [LibrariesWithoutRule].
 */
internal object LibraryEffectRules {

    private fun m(owner: String, vararg methods: String) = Matcher(owner, methods.toList())
    private fun m(owners: List<String>, methods: List<String>) = owners.map { Matcher(it, methods) }

    /** Command classes only: `SetParams.get()` and `JedisPool.getResource()` are no commands. */
    private val REDIS = listOf("UnifiedJedis", "RedisClient", "RedisClusterClient", "RedisSentinelClient", "MultiDbClient", "Jedis", "BinaryJedis", "Pipeline", "Transaction", "commands.")
        .map { "redis.clients.jedis.$it" } + listOf("io.lettuce.core.api.", "io.lettuce.core.cluster.api.")

    /** Jedis writes `getDel`, Lettuce `getdel`. */
    private fun commands(names: String) = names.trim().split(Regex("\\s+")).flatMap { listOf(it, it.lowercase()) }.distinct()

    private val REDIS_WRITES = commands(
        """
        append copy decr decrBy del eval evalsha expire expireAt fcall flushAll flushDB geoadd getDel getEx getSet
        hdel hexpire hincrBy hincrByFloat hmset hset hsetnx incr incrBy incrByFloat jsonDel jsonMerge jsonSet
        linsert lmove lmpop lpop lpush lpushx lrem lset ltrim blpop brpop mset msetnx persist pexpire pexpireAt pfadd psetex
        rename renamenx restore rpop rpoplpush rpush rpushx sadd sdiffstore sendCommand set setGet setbit setex setnx setrange
        sinterstore smove spop srem sunionstore unlink xack xadd xdel xgroupCreate xreadGroup xtrim
        zadd zincrby zinterstore zpopmax zpopmin zrem zremrangeByRank zremrangeByScore zunionstore
        """,
    )
    /** Operation names of other stores, as a span gives them. */
    val NON_SQL_WRITES: Set<String> = (REDIS_WRITES + listOf("findAndModify", "bulkWrite", "bulk", "index", "upsert")).map { it.uppercase() }.toSet()

    private val REDIS_READS = commands(
        """
        evalReadonly exists get getbit getrange hexists hget hgetAll hkeys hlen hmget hscan hvals jsonGet keys lindex llen lrange
        mget pfcount pttl scan scard sismember smembers smismember sort srandmember sscan strlen ttl type
        xlen xpending xrange xread zcard zcount zrange zrangeByScore zrank zrevrange zrevrank zscan zscore
        """,
    )

    private val MONGO = listOf("com.mongodb.client.MongoCollection", "com.mongodb.reactivestreams.client.MongoCollection", "com.mongodb.kotlin.client.")
    private val PERSISTENCE = listOf("jakarta.persistence.", "javax.persistence.")
    /** Repositories and templates, not the query objects next to them (`Update.update("field", value)`). */
    private val SPRING_DATA = listOf("", "jpa.", "mongodb.", "r2dbc.", "jdbc.", "elasticsearch.", "redis.", "cassandra.", "neo4j.").map { "org.springframework.data.${it}repository." } +
        listOf("mongodb.core.Mongo", "mongodb.core.ReactiveMongo", "r2dbc.core.R2dbcEntity", "jdbc.core.JdbcAggregate", "elasticsearch.core.Elasticsearch", "cassandra.core.Cassandra").map { "org.springframework.data.$it" }
    private val NATIVE_SESSION = listOf("org.hibernate.Session", "org.hibernate.StatelessSession", "org.hibernate.SharedSessionContract", "org.hibernate.reactive.")

    val DB_WRITE: List<Matcher> = m(REDIS, REDIS_WRITES) +
        m(MONGO, listOf("insert*", "update*", "replace*", "delete*", "bulkWrite", "findOneAnd*", "drop", "dropIndex*", "createIndex*", "renameCollection")) +
        m(SPRING_DATA, listOf("save*", "delete*", "insert*", "update*", "upsert", "remove*", "findAndModify", "findAndRemove")) +
        m(PERSISTENCE.flatMap { listOf(it + "Query", it + "TypedQuery") }, listOf("executeUpdate")) +
        m(NATIVE_SESSION, listOf("persist", "merge", "remove", "save", "saveOrUpdate", "update*", "delete*", "insert*", "upsert*")) +
        listOf(
            m("org.hibernate.query.", "executeUpdate"),
            m("org.springframework.data.redis.core.", "set", "setIfAbsent", "setIfPresent", "setBit", "put*", "add", "increment", "decrement", "expire", "leftPush*", "rightPush*", "leftPop", "rightPop", "getAndSet", "getAndDelete", "getAndExpire", "execute", "unlink"),
            m("com.azure.cosmos.", "createItem", "upsertItem", "replaceItem", "patchItem", "deleteItem", "deleteAllItems*", "executeBulkOperations", "executeCosmosBatch"),
            m("com.azure.data.tables.", "createEntity*", "upsertEntity*", "updateEntity*", "deleteEntity*", "submitTransaction*"),
            m("co.elastic.clients.elasticsearch.Elasticsearch", "index", "create", "update", "updateByQuery", "delete", "deleteByQuery", "bulk", "reindex"),
            m("org.opensearch.client.opensearch.OpenSearch", "index", "create", "update", "updateByQuery", "delete", "deleteByQuery", "bulk", "reindex"),
            // The statement is a string: like `java.sql` `execute`, it may write.
            m("com.datastax.oss.driver.api.core.CqlSession", "execute", "executeAsync"),
            m("com.datastax.oss.driver.api.core.cql.", "execute", "executeAsync"),
            m("io.r2dbc.spi.Statement", "execute"), m("io.r2dbc.spi.Batch", "execute"),
            m("io.vertx.sqlclient.Query", "execute"), m("io.vertx.sqlclient.PreparedQuery", "execute", "executeBatch"),
            // `session.run(query.asUpdate)`: what is run decides, and that is a property of the query.
            m("kotliquery.Query", "getAsUpdate", "getAsUpdateAndReturnGeneratedKey", "getAsExecute"),
            m("kotliquery.Session", "update", "updateAndReturnGeneratedKey", "execute", "batch*"),
        )

    val DB_READ: List<Matcher> = m(REDIS, REDIS_READS) +
        m(MONGO, listOf("find", "findOne", "aggregate", "countDocuments", "estimatedDocumentCount", "distinct")) +
        m(SPRING_DATA, listOf("find*", "exists*", "count*")) +
        m(NATIVE_SESSION, listOf("get", "getMultiple", "find", "findMultiple", "load", "refresh", "createQuery", "createSelectionQuery", "createNativeQuery", "createNamedQuery")) +
        listOf(
            m("org.springframework.data.redis.core.", "get", "multiGet", "hasKey", "keys", "entries", "range", "members", "isMember", "size", "getExpire"),
            m("com.azure.cosmos.", "readItem", "readMany", "readAllItems", "queryItems"),
            m("com.azure.data.tables.", "getEntity*", "listEntities"),
            m("co.elastic.clients.elasticsearch.Elasticsearch", "search", "msearch", "get", "mget", "count", "exists"),
            m("org.opensearch.client.opensearch.OpenSearch", "search", "msearch", "get", "mget", "count", "exists"),
            m("kotliquery.Session", "list", "single", "forEach"),
        )

    val DB_COMMIT: List<Matcher> = m(PERSISTENCE.map { it + "EntityTransaction" }, listOf("commit")) +
        listOf(m("org.hibernate.Transaction", "commit"), m("io.r2dbc.spi.Connection", "commitTransaction"), m("io.vertx.sqlclient.Transaction", "commit"))

    val DB_ROLLBACK: List<Matcher> = m(PERSISTENCE.map { it + "EntityTransaction" }, listOf("rollback")) +
        listOf(m("org.hibernate.Transaction", "rollback"), m("io.r2dbc.spi.Connection", "rollbackTransaction"), m("io.vertx.sqlclient.Transaction", "rollback"))

    private val VERBS = listOf("get", "post", "put", "delete", "head", "options", "trace", "method")

    val HTTP: List<Matcher> =
        m(listOf("jakarta", "javax").flatMap { listOf("$it.ws.rs.client.Invocation\$Builder", "$it.ws.rs.client.SyncInvoker", "$it.ws.rs.client.AsyncInvoker") }, VERBS) +
            m(listOf("jakarta.ws.rs.client.Invocation", "javax.ws.rs.client.Invocation"), listOf("invoke", "submit")) +
            listOf(
                m("org.apache.http.client.", "execute"), m("org.apache.http.impl.client.", "execute"),
                m("org.apache.http.nio.client.", "execute"), m("org.apache.http.impl.nio.client.", "execute"),
                m("org.apache.hc.client5.http.", "execute", "executeOpen"),
                m("java.net.HttpURLConnection", "getInputStream", "getResponseCode"),
                m("javax.net.ssl.HttpsURLConnection", "getInputStream", "getResponseCode"),
                m("retrofit2.Call", "execute", "enqueue"),
                m("com.google.api.client.http.HttpRequest", "execute", "executeAsync"),
                m("io.vertx.ext.web.client.HttpRequest", "send*"),
                m("com.azure.core.http.HttpClient", "send*"),
            )

    val REMOTE: List<Matcher> = listOf(
        m("io.grpc.stub.ClientCalls", "async*", "blocking*", "future*"),
        m("io.grpc.kotlin.ClientCalls", "unaryRpc", "clientStreamingRpc", "serverStreamingRpc", "bidiStreamingRpc"),
        m("jakarta.xml.ws.Dispatch", "invoke*"), m("javax.xml.ws.Dispatch", "invoke*"),
        m("javax.naming.directory.", "search", "modifyAttributes", "createSubcontext", "destroySubcontext"),
        m("com.amazonaws.services.", "putObject*", "getObject*", "deleteObject*", "sendMessage*", "publish*", "invoke*", "putItem", "getItem", "updateItem", "deleteItem", "query", "scan"),
        m("com.google.cloud.storage.Storage", "create*", "delete", "get", "list", "readAllBytes", "update", "copy", "writer"),
    )

    val EVENT: List<Matcher> = listOf(
        m("com.azure.messaging.eventgrid.", "send*"),
        m("com.azure.storage.queue.", "sendMessage*"),
        m("jakarta.jms.", "send", "publish"), m("javax.jms.", "send", "publish"),
        m("org.springframework.jms.core.", "send*", "convertAndSend"),
        m("com.rabbitmq.client.", "basicPublish"),
        m("org.springframework.amqp.", "send*", "convertAndSend", "convertSendAndReceive*"),
        m("org.apache.pulsar.client.api.", "send", "sendAsync"),
        m("io.nats.client.", "publish*", "request*"),
        m("com.google.cloud.pubsub.v1.Publisher", "publish"),
        m("org.eclipse.microprofile.reactive.messaging.", "send"),
    ) + m(REDIS, listOf("publish")) + m("org.springframework.data.redis.core.", "convertAndSend")

    val MAIL: List<Matcher> = listOf(
        m("jakarta.mail.Transport", "send", "sendMessage"), m("javax.mail.Transport", "send", "sendMessage"),
        m("org.springframework.mail.", "send"),
    )
}

/**
 * Libraries that do I/O but have no rule, by package prefix. A call into one is not an effect cnav can name, but
 * "no effects found" would be wrong, so they are listed instead.
 */
object LibrariesWithoutRule {

    val PREFIXES: Map<String, String> = mapOf(
        "org.redisson." to "Redisson", "com.couchbase.client." to "Couchbase", "com.clickhouse." to "ClickHouse",
        "com.influxdb." to "InfluxDB", "org.neo4j.driver." to "Neo4j", "org.apache.hadoop.hbase.client." to "HBase",
        "net.spy.memcached." to "Memcached", "com.aerospike.client." to "Aerospike", "com.mongodb.async.client." to "MongoDB async",
        "org.elasticsearch.client." to "Elasticsearch REST client", "org.opensearch.client.RestClient" to "OpenSearch REST client",
        "org.jdbi.v3." to "JDBI", "org.apache.ibatis.session." to "MyBatis", "org.springframework.r2dbc." to "Spring R2DBC", "com.google.cloud.bigquery." to "BigQuery",
        "com.google.cloud.firestore." to "Firestore", "com.google.cloud.spanner." to "Spanner",
        "org.asynchttpclient." to "AsyncHttpClient", "org.eclipse.jetty.client." to "Jetty HTTP client", "reactor.netty.http.client." to "Reactor Netty HTTP client",
        "feign." to "Feign", "kong.unirest." to "Unirest", "com.github.kittinunf.fuel." to "Fuel", "com.apollographql." to "Apollo GraphQL",
        "io.fabric8.kubernetes.client." to "Fabric8 Kubernetes client", "io.kubernetes.client." to "Kubernetes client",
        "org.apache.rocketmq.client." to "RocketMQ", "org.apache.camel." to "Camel", "org.springframework.integration." to "Spring Integration",
        "org.apache.dubbo." to "Dubbo", "org.apache.thrift." to "Thrift", "java.rmi." to "RMI",
        "com.openai." to "OpenAI", "com.anthropic." to "Anthropic", "org.springframework.ai." to "Spring AI", "dev.langchain4j." to "LangChain4j",
        "com.slack.api." to "Slack", "com.twilio." to "Twilio", "com.sendgrid." to "SendGrid", "com.stripe." to "Stripe",
        "java.net.Socket" to "Java sockets", "java.net.DatagramSocket" to "Java sockets", "java.nio.channels.SocketChannel" to "Java sockets",
    )

    fun nameOf(call: no.f12.codenavigator.navigation.relations.callgraph.MethodRef): String? =
        PREFIXES.entries.firstOrNull { call.className.value.startsWith(it.key) }?.value
}
