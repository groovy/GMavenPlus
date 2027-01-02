# GMavenPlus Plugin #

## Introduction ##
GMavenPlus is a rewrite of [GMaven](https://github.com/groovy/gmaven), a [Maven](https://maven.apache.org/) plugin that allows you to integrate [Groovy](https://groovy-lang.org/) into your Maven projects.

You should find everything you need to know about its use in the [wiki](https://github.com/groovy/GMavenPlus/wiki). For more information, check out the [Maven site](https://groovy.github.io/GMavenPlus/index.html).

## Incremental compilation and stub generation ##

Set `<useIncrementalCompilation>true</useIncrementalCompilation>` in the GMavenPlus configuration or pass `-DuseIncrementalCompilation=true` to enable module-level incremental compilation and stub generation for main and test sources. The default is false. This switch is independent of the Maven Compiler Plugin's `maven.compiler.useIncrementalCompilation` property.

Run without `clean` to reuse the state under `target/maven-status`. Changes to sources, compiler settings, the selected Java runtime, dependency contents or generated files trigger a full rebuild of the affected execution. Compilation also checks sibling classes so that Java compilation cannot silently replace Groovy output.

## Incremental GroovyDoc ##

Set `<useIncrementalGroovyDoc>true</useIncrementalGroovyDoc>` in the plugin configuration or pass `-DuseIncrementalGroovyDoc=true` to reuse documentation between builds. This is disabled by default and independent of `useIncrementalCompilation`. Run without `clean` to retain the previous output and its state under `target/maven-status`.

The main and test GroovyDoc goals, their JAR goals and their Maven Site reports check sources, package and overview files, stylesheets, options, templates, classpath contents and generated files. A change regenerates the whole module's documentation. Goals writing to the same directory share the last successful generation. JAR goals still rebuild the archive and attach it when requested. Site reports still require an `index.html` landing page.

Custom tools that read additional inputs outside the configured files and classpath should leave this option disabled.

## Groovydoc in Maven Site ##

Configure the Groovydoc reports under `reporting` to generate API documentation and add links to Maven Site's Project Reports page:

```xml
<reporting>
  <plugins>
    <plugin>
      <groupId>org.codehaus.gmavenplus</groupId>
      <artifactId>gmavenplus-plugin</artifactId>
      <version>5.1.1-SNAPSHOT</version>
      <reportSets>
        <reportSet>
          <reports>
            <report>groovydoc-report</report>
            <report>groovydocTests-report</report>
          </reports>
        </reportSet>
      </reportSets>
    </plugin>
  </plugins>
</reporting>
```

Use Maven Site Plugin 3.21.0 and run `mvn site`. Include `groovy` and `groovy-groovydoc` dependencies for your Groovy version in the consuming project; use `org.codehaus.groovy` for Groovy 2.5/3 or `org.apache.groovy` for Groovy 4/5.

The main report generates `gapidocs/index.html` and the test report generates `testgapidocs/index.html` beneath the site output directory (normally `target/site`). Select only the reports you need. Reports with no matching sources are omitted, and `-DskipGroovydoc=true` skips both reports.

The reports support the same source selection, Java source inclusion, templates, classpath, and documentation options as the corresponding standalone goals. Custom top-level templates must generate `index.html` for the report link. Put these options in the reporting plugin's `configuration` for site generation. Maven Site supplies the shared `reportOutputDirectory`, defaulting to `${project.reporting.outputDirectory}`; the standalone `groovyDocOutputDirectory` and `testGroovyDocOutputDirectory` parameters do not control report paths.

The existing `groovydoc`, `groovydocTests`, `groovydoc-jar`, and `groovydocTests-jar` goals retain their standalone behavior. The report goals also run directly, using the site output directory:

```text
mvn org.codehaus.gmavenplus:gmavenplus-plugin:5.1.1-SNAPSHOT:groovydoc-report
mvn org.codehaus.gmavenplus:gmavenplus-plugin:5.1.1-SNAPSHOT:groovydocTests-report
```

For multi-module projects, use the aggregate goals to generate unified Groovydoc at the execution root across all reactor modules:

- `groovydoc-aggregate` / `groovydocTests-aggregate`: standalone aggregated Groovydoc in the root project's `target/gapidocs` / `target/testgapidocs`.
- `groovydoc-aggregate-jar` / `groovydocTests-aggregate-jar`: aggregated Groovydoc JARs attached to the root project. By default, these goals skip packaging when generation is disabled or no sources match. Set `invokeGroovyDoc=false` to package existing documentation.
- `groovydoc-aggregate-report` / `groovydocTests-aggregate-report`: aggregated Maven Site reports generated only at the execution root, in `aggregate-gapidocs/index.html` / `aggregate-testgapidocs/index.html` beneath the site's output directory.

Aggregate goals include distinct classes declared in files with the same relative path in different modules. When you narrow the reactor with `-pl`, the next aggregate generation removes tracked pages for omitted modules, even when incremental generation is disabled. Cleanup preserves untracked files and pages you edited. Run `clean` once if you have stale output from a build that did not track generated files.

The aggregate reports can run alongside the ordinary reports. They resolve Groovy dependencies from the reactor modules, so a parent POM can generate the reports even when only its children declare Groovy. If a child depends on a sibling JAR, run `mvn package site` so Maven can resolve that JAR when building the child's site.

For direct invocation, put plugin options under `build/plugins` or `build/pluginManagement`; Maven does not apply the `reporting` configuration to direct goals.

---
![ci](https://github.com/groovy/GMavenPlus/actions/workflows/ci.yaml/badge.svg?branch=master)
