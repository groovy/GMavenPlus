package org.codehaus.gmavenplus.mojo;

import org.apache.maven.plugins.annotations.Parameter;
import org.codehaus.gmavenplus.model.IncludeClasspath;
import org.codehaus.gmavenplus.model.internal.Version;
import org.codehaus.gmavenplus.util.ForkedGroovyCompiler;
import org.codehaus.gmavenplus.util.GroovyCompiler;
import org.codehaus.gmavenplus.util.IncrementalBuildTracker;

import java.io.File;
import java.lang.reflect.InvocationTargetException;
import java.net.MalformedURLException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;


/**
 * The base generate stubs mojo, which all generate stubs mojos extend.
 *
 * @author Keegan Witt
 */
public abstract class AbstractGenerateStubsMojo extends AbstractGroovyStubSourcesMojo {

    /**
     * Groovy 1.8.2 version.
     */
    protected static final Version GROOVY_1_8_2 = new Version(1, 8, 2);

    /**
     * The encoding of source files.
     */
    @Parameter(defaultValue = "${project.build.sourceEncoding}")
    protected String sourceEncoding;

    /**
     * The Groovy compiler bytecode compatibility. One of
     * <ul>
     *   <li>1.4 (or 4)</li>
     *   <li>1.5 (or 5)</li>
     *   <li>1.6 (or 6)</li>
     *   <li>1.7 (or 7)</li>
     *   <li>1.8 (or 8)</li>
     *   <li>9 (or 1.9)</li>
     *   <li>10</li>
     *   <li>11</li>
     *   <li>12</li>
     *   <li>13</li>
     *   <li>14</li>
     *   <li>15</li>
     *   <li>16</li>
     *   <li>17</li>
     *   <li>18</li>
     *   <li>19</li>
     *   <li>20</li>
     *   <li>21</li>
     *   <li>22</li>
     *   <li>23</li>
     *   <li>24</li>
     *   <li>25</li>
     * </ul>
     * Using 1.6 (or 6) or 1.7 (or 7) requires Groovy &gt;= 2.1.3.
     * Using 1.8 (or 8) requires Groovy &gt;= 2.3.3.
     * Using 9 (or 1.9) requires Groovy &gt;= 2.5.3, or Groovy &gt;= 2.6.0 alpha 4, or Groovy &gt;= 3.0.0 alpha 2.
     * Using 9 (or 1.9) with invokedynamic requires Groovy &gt;= 2.5.3, or Groovy &gt;= 3.0.0 alpha 2, but not any 2.6 versions.
     * Using 10, 11, or 12 requires Groovy &gt;= 2.5.3, or Groovy &gt;= 3.0.0 alpha 4, but not any 2.6 versions.
     * Using 13 requires Groovy &gt;= 2.5.7, or Groovy &gt;= 3.0.0-beta-1, but not any 2.6 versions.
     * Using 14 requires Groovy &gt;= 3.0.0 beta-2.
     * Using 15 requires Groovy &gt;= 3.0.3.
     * Using 16 requires Groovy &gt;= 3.0.6.
     * Using 17 requires Groovy &gt;= 3.0.8 or Groovy &gt; 4.0.0-alpha-3.
     * Using 18 requires Groovy &gt; 4.0.0-beta-1.
     * Using 19 requires Groovy &gt; 4.0.2.
     * Using 20 requires Groovy &gt; 4.0.6.
     * Using 21 requires Groovy &gt; 4.0.11.
     * Using 22 requires Groovy &gt; 4.0.16 or Groovy &gt; 5.0.0-alpha-3.
     * Using 23 requires Groovy &gt; 4.0.21 or Groovy &gt; 5.0.0-alpha-8.
     * Using 24 requires Groovy &gt; 4.0.24 or Groovy &gt; 5.0.0-alpha-11.
     * Using 25 requires Groovy &gt; 4.0.27 or Groovy &gt; 5.0.0-alpha-13.
     * If unset, this uses <code>maven.compiler.release</code>, then <code>maven.compiler.target</code>,
     * then a Groovy-version-appropriate default (<code>1.5</code> for Groovy &lt; 2.1.3, <code>1.7</code>
     * for Groovy 2.1.3-2.3.2, <code>1.8</code> for Groovy 2.3.3-4.x, <code>11</code> for Groovy 5.x,
     * and <code>17</code> for Groovy 6.x+).
     *
     * @since 1.0-beta-3
     */
    @Parameter
    protected String targetBytecode;

    /**
     * Whether to check that the version of Groovy used is able to use the requested <code>targetBytecode</code>.
     *
     * @since 1.9.0
     */
    @Parameter(property = "skipBytecodeCheck", defaultValue = "false")
    protected boolean skipBytecodeCheck;

    /**
     * Whether Groovy compiler should be set to debug.
     */
    @Parameter(defaultValue = "false")
    protected boolean debug;

    /**
     * Whether Groovy compiler should be set to verbose.
     */
    @Parameter(defaultValue = "false")
    protected boolean verbose;

    /**
     * Groovy compiler warning level. Should be one of:
     * <dl>
     *   <dt>0</dt>
     *     <dd>None</dd>
     *   <dt>1</dt>
     *     <dd>Likely Errors</dd>
     *   <dt>2</dt>
     *     <dd>Possible Errors</dd>
     *   <dt>3</dt>
     *     <dd>Paranoia</dd>
     * </dl>
     */
    @Parameter(defaultValue = "1")
    protected int warningLevel;

    /**
     * Groovy compiler error tolerance (the number of non-fatal errors (per unit) that should be tolerated before compilation is aborted).
     */
    @Parameter(defaultValue = "0")
    protected int tolerance;

    /**
     * What classpath to include. One of
     * <ul>
     *   <li>PROJECT_ONLY</li>
     *   <li>PROJECT_AND_PLUGIN</li>
     *   <li>PLUGIN_ONLY</li>
     * </ul>
     * Uses the same scope as the required dependency resolution of this mojo. Use only if you know what you're doing.
     *
     * @since 1.8.0
     */
    @Parameter(defaultValue = "PROJECT_ONLY")
    protected IncludeClasspath includeClasspath;

    /**
     * Whether to check for changes in sources, configuration, and dependencies before generating stubs, skipping stub
     * generation when existing stubs are up to date and cleaning stale stubs before regenerating.
     *
     * @since 6.0.0
     */
    @Parameter(property = "useIncrementalCompilation", defaultValue = "false")
    protected boolean useIncrementalCompilation = false;

    /**
     * The Maven ToolchainManager.
     */
    @javax.inject.Inject
    protected org.apache.maven.toolchain.ToolchainManager toolchainManager;

    protected boolean stubsGenerated = true;

    /**
     * Performs the stub generation on the specified source files.
     *
     * @param stubSources     the sources to perform stub generation on
     * @param classpath       The classpath to use for compilation
     * @param outputDirectory the directory to write the stub files to
     * @throws ClassNotFoundException    when a class needed for stub generation cannot be found
     * @throws InstantiationException    when a class needed for stub generation cannot be instantiated
     * @throws IllegalAccessException    when a method needed for stub generation cannot be accessed
     * @throws InvocationTargetException when a reflection invocation needed for stub generation cannot be completed
     * @throws MalformedURLException     when a classpath element provides a malformed URL
     */
    protected synchronized void doStubGeneration(final Set<File> stubSources, final List<?> classpath, final File outputDirectory) throws ClassNotFoundException, InvocationTargetException, IllegalAccessException, InstantiationException, MalformedURLException {
        stubsGenerated = false;
        IncrementalBuildTracker tracker = createIncrementalBuildTracker(outputDirectory);
        if (!useIncrementalCompilation) {
            tracker.clearState();
            tracker = null;
        }
        if (stubSources == null || stubSources.isEmpty()) {
            if (tracker != null) {
                tracker.cleanPreviousOutputs(outputDirectory);
            }
            getLog().info("No sources specified for stub generation. Skipping.");
            return;
        }

        String resolvedTargetBytecode = resolveTargetBytecode(targetBytecode);
        org.apache.maven.toolchain.Toolchain toolchain = toolchainManager != null ? toolchainManager.getToolchainFromBuildContext("jdk", session) : null;
        String executable = resolveJavaExecutable(toolchain);
        Map<String, String> stubOptions = buildStubOptions(resolvedTargetBytecode, executable);
        Set<File> ignoredClasspathDirectories = getIgnoredClasspathDirectories();
        List<?> effectiveClasspath = getEffectiveIncrementalClasspath(classpath, includeClasspath);
        Map<String, IncrementalBuildTracker.FileFingerprint> filesBeforeBuild = Collections.emptyMap();
        if (tracker != null) {
            String cause = tracker.detectRebuildCause(
                    stubSources,
                    effectiveClasspath,
                    outputDirectory,
                    ignoredClasspathDirectories,
                    false,
                    null,
                    stubOptions);
            if (cause == null) {
                getLog().info("Nothing to generate - all stubs are up to date.");
                return;
            }
            getLog().info("Regenerating stubs because of " + cause + ".");
            filesBeforeBuild = tracker.prepareForRebuild(outputDirectory);
        }

        org.codehaus.gmavenplus.model.GroovyStubConfiguration configuration = new org.codehaus.gmavenplus.model.GroovyStubConfiguration(stubSources, classpath, outputDirectory);
        configuration.setIncludeClasspath(includeClasspath);
        configuration.setSkipBytecodeCheck(skipBytecodeCheck);
        configuration.setDebug(debug);
        configuration.setVerbose(verbose);
        configuration.setWarningLevel(warningLevel);
        configuration.setTolerance(tolerance);
        configuration.setSourceEncoding(sourceEncoding);
        configuration.setTargetBytecode(resolvedTargetBytecode);

        boolean generated;
        if (executable != null) {
            getLog().info("Toolchain in gmavenplus-plugin: " + toolchain);
            generated = performForkedStubGeneration(configuration, executable);
        } else {
            getLog().info("Performing in-process stub generation");
            generated = performInProcessStubGeneration(configuration, classpath);
        }

        if (!generated) {
            return;
        }
        if (tracker != null) {
            tracker.recordRebuildSuccess(
                    stubSources,
                    effectiveClasspath,
                    outputDirectory,
                    ignoredClasspathDirectories,
                    filesBeforeBuild,
                    null,
                    stubOptions);
        }
        stubsGenerated = true;
    }

    protected Set<File> getIgnoredClasspathDirectories() {
        return Collections.emptySet();
    }

    protected Map<String, String> buildStubOptions(String resolvedTargetBytecode, String executable) {
        Map<String, String> options = new LinkedHashMap<>();
        options.put("sourceEncoding", String.valueOf(sourceEncoding));
        options.put("targetBytecode", String.valueOf(resolvedTargetBytecode));
        options.put("skipBytecodeCheck", Boolean.toString(skipBytecodeCheck));
        options.put("debug", Boolean.toString(debug));
        options.put("verbose", Boolean.toString(verbose));
        options.put("warningLevel", Integer.toString(warningLevel));
        options.put("tolerance", Integer.toString(tolerance));
        options.put("includeClasspath", String.valueOf(includeClasspath));
        addJavaOptions(options, executable);
        return options;
    }

    protected boolean performInProcessStubGeneration(org.codehaus.gmavenplus.model.GroovyStubConfiguration configuration, List<?> classpath) throws MalformedURLException, ClassNotFoundException, InvocationTargetException, InstantiationException, IllegalAccessException {
        setupClassWrangler(classpath, includeClasspath);
        try {
            logPluginClasspath();
            classWrangler.logGroovyVersion(mojoExecution.getMojoDescriptor().getGoal());

            // Note: GroovyCompiler handles minGroovyVersion check now in generateStubs

            GroovyCompiler compiler = new GroovyCompiler(classWrangler, getLog());
            return compiler.generateStubsIfSupported(configuration);
        } finally {
            closeClassWrangler();
        }
    }

    protected boolean performForkedStubGeneration(org.codehaus.gmavenplus.model.GroovyStubConfiguration configuration, String javaExecutable) throws InvocationTargetException {
        try {
            // Write configuration to file
            File configFile = File.createTempFile("groovy-stub-config", ".ser");
            configFile.deleteOnExit();
            try (java.io.ObjectOutputStream oos = new java.io.ObjectOutputStream(java.nio.file.Files.newOutputStream(configFile.toPath()))) {
                oos.writeObject(configuration);
            }

            // Build classpath for forked process (plugin + dependencies)
            String forkClasspath = buildForkClasspath();

            List<String> command = new java.util.ArrayList<>();
            command.add(javaExecutable);
            command.add("-cp");
            command.add(forkClasspath);
            command.add("org.codehaus.gmavenplus.util.ForkedGroovyCompiler");
            command.add(configFile.getAbsolutePath());

            ProcessBuilder pb = new ProcessBuilder(command);
            pb.inheritIO();
            Process process = pb.start();
            int exitCode = process.waitFor();

            if (exitCode == ForkedGroovyCompiler.SKIPPED) {
                return false;
            }
            if (exitCode != 0) {
                throw new InvocationTargetException(new RuntimeException("Forked stub generation failed with exit code " + exitCode));
            }
            return true;
        } catch (java.io.IOException | InterruptedException e) {
            throw new InvocationTargetException(e);
        }
    }

    protected String buildForkClasspath() {
        StringBuilder cp = new StringBuilder();
        // Add plugin artifact
        cp.append(pluginDescriptor.getPluginArtifact().getFile().getAbsolutePath());

        // Add plugin dependencies
        for (org.apache.maven.artifact.Artifact artifact : pluginDescriptor.getArtifacts()) {
            cp.append(File.pathSeparator);
            cp.append(artifact.getFile().getAbsolutePath());
        }

        // Add maven-plugin-api jar which is 'provided' so not in getArtifacts()
        try {
            Class<?> logClass = org.apache.maven.plugin.logging.Log.class;
            java.security.CodeSource codeSource = logClass.getProtectionDomain().getCodeSource();
            if (codeSource != null) {
                String logJar = new File(codeSource.getLocation().toURI()).getAbsolutePath();
                cp.append(File.pathSeparator).append(logJar);
            }
        } catch (Exception e) {
            getLog().warn("Could not find maven-plugin-api jar to add to fork classpath", e);
        }

        return cp.toString();
    }

    /**
     * Logs the stubs that have been generated.
     *
     * @param outputDirectory the output directory for the stubs
     */
    protected void logGeneratedStubs(File outputDirectory) {
        Set<File> stubs = getStubs(outputDirectory);
        getLog().info("Generated " + stubs.size() + " stub" + (stubs.size() != 1 ? "s" : "") + ".");
    }

    /**
     * Resets the last-modified timestamp of each generated stub to {@code 0L} (1970-01-01) as a fix for MGROOVY-187.
     * <p>
     * In joint Java/Groovy builds, {@code maven-compiler-plugin} compiles generated stubs before {@code gplus:compile}
     * overwrites them with real Groovy bytecode. Without resetting stub timestamps, forked {@code generate-sources}
     * lifecycles (such as {@code source:jar} or {@code javadoc:javadoc}) or non-clean builds with incremental
     * compilation disabled can make regenerated stubs appear newer than existing compiled Groovy {@code .class} files,
     * causing {@code javac} to overwrite them with stub bytecode that throws
     * {@code java.lang.InternalError: Stubbed method}. Keeping stubs at {@code 0L} also avoids unnecessary full
     * {@code javac} rebuilds on Groovy-only edits while leaving stubs available for clean builds and Javadoc.
     * <p>
     * Trade-off: changing a Groovy method signature referenced by Java without modifying any {@code .java} file or
     * adding/removing a stub file will not trigger {@code maven-compiler-plugin} on a non-clean build.
     *
     * @param stubs the files on which to reset the modified date
     * @see IncrementalBuildTracker
     */
    protected void resetStubModifiedDates(final Set<File> stubs) {
        for (File stub : stubs) {
            boolean success = stub.setLastModified(0L);
            if (!success) {
                getLog().warn("Unable to set modified time on stub " + stub.getAbsolutePath() + ".");
            }
        }
    }




}
