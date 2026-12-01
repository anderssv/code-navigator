package no.f12.codenavigator.gradle

import no.f12.codenavigator.VersionText
import no.f12.codenavigator.formatting.OutputWrapper
import no.f12.codenavigator.registry.BuildTool
import no.f12.codenavigator.registry.ParamDef
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault

@DisableCachingByDefault(because = "Produces console output only")
abstract class VersionTask : CodeNavigatorTask() {

    @TaskAction
    fun showVersion() {
        val format = ParamDef.parseFormat(buildOptionsMap())
        logger.quiet(OutputWrapper.formatAndWrap(format) { VersionText.generate(BuildTool.GRADLE, it) })
    }
}
