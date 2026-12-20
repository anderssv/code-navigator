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
}
