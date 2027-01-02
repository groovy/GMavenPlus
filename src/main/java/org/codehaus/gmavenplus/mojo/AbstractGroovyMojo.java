package org.codehaus.gmavenplus.mojo;

import org.apache.maven.artifact.Artifact;
import org.apache.maven.execution.MavenSession;
import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecution;
import org.apache.maven.plugins.annotations.Parameter;
import org.apache.maven.project.MavenProject;
import org.apache.maven.toolchain.Toolchain;
import org.apache.maven.plugin.descriptor.PluginDescriptor;
import org.codehaus.gmavenplus.model.IncludeClasspath;
import org.codehaus.gmavenplus.model.internal.Version;
import org.codehaus.gmavenplus.util.ClassWrangler;
import org.codehaus.gmavenplus.util.GroovyCompiler;
import org.codehaus.gmavenplus.util.IncrementalBuildTracker;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.net.MalformedURLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import static java.util.Collections.emptyList;


/**
 * The base mojo class, which all other mojos extend.
 *
 * @author Keegan Witt
 */
public abstract class AbstractGroovyMojo extends AbstractMojo {

    /**
     * The pattern defining Groovy files.
     */
    protected static final String GROOVY_SOURCES_PATTERN = "**" + File.separator + "*.groovy";

    /**
     * The pattern defining Java stub files.
     */
    protected static final String JAVA_SOURCES_PATTERN = "**" + File.separator + "*.java";

    private static final String MAVEN_COMPILER_RELEASE = "maven.compiler.release";

    private static final String MAVEN_COMPILER_TARGET = "maven.compiler.target";

    /**
     * Java 1.7 version.
     */
    protected static final Version JAVA_1_7 = new Version(1, 7);

    /**
     * Java 1.8 version.
     */
    protected static final Version JAVA_1_8 = new Version(1, 8);

    /**
     * Java 1.8 version.
     */
    protected static final Version JAVA_12 = new Version(12);

    /**
     * Groovy 1.5.0 version.
     */
    protected static final Version GROOVY_1_5_0 = new Version(1, 5, 0);

    /**
     * The wrangler to use to work with Groovy classes, classpaths, classLoaders, and versions.
     */
    protected ClassWrangler classWrangler;

    // note that all supported parameter expressions can be found here: https://git-wip-us.apache.org/repos/asf?p=maven.git;a=blob;f=maven-core/src/main/java/org/apache/maven/plugin/PluginParameterExpressionEvaluator.java;hb=HEAD

    /**
     * The Maven project this plugin is being used on.
     */
    @Parameter(property = "project", required = true, readonly = true)
    protected MavenProject project;

    /**
     * The Maven Session this plugin is being used on.
     */
    @Parameter(property = "session", required = true, readonly = true)
    protected MavenSession session;

    /**
     * The plugin dependencies.
     */
    @Parameter(property = "plugin.artifacts", required = true, readonly = true)
    protected List<Artifact> pluginArtifacts;

    /**
     * The plugin's mojo execution.
     */
    @Parameter(property = "mojoExecution", required = true, readonly = true)
    protected MojoExecution mojoExecution;

    /**
     * The plugin descriptor.
     */
    @Parameter(defaultValue = "${plugin}", readonly = true)
    protected PluginDescriptor pluginDescriptor;

    /**
     * The minimum version of Groovy that this mojo supports (1.5.0 by
     * default, but other mojos can override).
     */
    protected Version minGroovyVersion = GROOVY_1_5_0;

    /**
     * Logs the plugin classpath.
     */
    protected void logPluginClasspath() {
        if (pluginArtifacts != null && getLog().isDebugEnabled()) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < pluginArtifacts.size(); i++) {
                sb.append(pluginArtifacts.get(i).getFile());
                if (i < pluginArtifacts.size() - 1) {
                    sb.append(", ");
                }
            }
            getLog().debug("Plugin classpath:\n" + sb);
        }
    }

    /**
     * Determines whether the version of Java executing this mojo supports invokedynamic (is at least 1.7).
     *
     * @return <code>true</code> if the running Java supports invokedynamic, <code>false</code> otherwise
     */
    protected boolean isJavaSupportIndy() {
        return getJavaVersion().compareTo(JAVA_1_7, false) >= 0;
    }

    /**
     * Determines whether the version of Java executing this mojo supports preview features (is at least 12).
     *
     * @return <code>true</code> if the running Java supports preview features, <code>false</code> otherwise
     */
    protected boolean isJavaSupportPreviewFeatures() {
        return getJavaVersion().compareTo(JAVA_12, false) >= 0;
    }

    /**
     * Determines whether the version of Java executing this mojo supports JEP 118 (is at least 1.8).
     *
     * @return <code>true</code> if the running Java supports parameters, <code>false</code> otherwise
     */
    protected boolean isJavaSupportParameters() {
        return getJavaVersion().compareTo(JAVA_1_8, false) >= 0;
    }

    /**
     * Gets the version of Java executing this mojo as a Version object.
     *
     * @return a Version object of the running Java version
     */
    protected Version getJavaVersion() {
        return Version.parseFromString(getJavaVersionString());
    }

    /**
     * Gets the version of Java executing this mojo as a String.
     *
     * @return a String of the running Java version
     */
    protected String getJavaVersionString() {
        return System.getProperty("java.version");
    }

    /**
     * Determines whether this mojo can be run with the version of Groovy supplied.
     *
     * @return <code>true</code> only if the version of Groovy supports this mojo
     */
    protected boolean groovyVersionSupportsAction() {
        return classWrangler.getGroovyVersion() != null && groovyAtLeast(minGroovyVersion);
    }

    /**
     * Determines whether the detected Groovy version is the specified version or newer.
     *
     * @param version the version to compare the detected Groovy version to
     * @return <code>true</code> if the detected Groovy version is the specified version or newer, <code>false</code> otherwise
     */
    protected boolean groovyAtLeast(Version version) {
        return ClassWrangler.groovyAtLeast(classWrangler.getGroovyVersion(), version);
    }

    /**
     * Determines whether the detected Groovy version is the specified version.
     *
     * @param version the version to compare the detected Groovy version to
     * @return <code>true</code> if the detected Groovy version is the specified version, <code>false</code> otherwise
     */
    protected boolean groovyIs(Version version) {
        return ClassWrangler.groovyIs(classWrangler.getGroovyVersion(), version);
    }

    /**
     * Determines whether the detected Groovy version is newer than the specified version.
     *
     * @param version the version to compare the detected Groovy version to
     * @return <code>true</code> if the detected Groovy version is newer than the specified version, <code>false</code> otherwise
     */
    protected boolean groovyNewerThan(Version version) {
        return ClassWrangler.groovyNewerThan(classWrangler.getGroovyVersion(), version);
    }

    /**
     * Determines whether the detected Groovy version is older than the specified version.
     *
     * @param version the version to compare the detected Groovy version to
     * @return <code>true</code> if the detected Groovy version is older than the specified version, <code>false</code> otherwise
     */
    protected boolean groovyOlderThan(Version version) {
        return ClassWrangler.groovyOlderThan(classWrangler.getGroovyVersion(), version);
    }

    /**
     * Gets whether the version of Groovy on the classpath supports invokedynamic.
     *
     * @return <code>true</code> if the version of Groovy uses invokedynamic,
     * <code>false</code> if not or Groovy dependency cannot be found
     */
    protected boolean isGroovyIndy() {
        return classWrangler.isGroovyIndy();
    }

    protected static String resolveTargetBytecode(String targetBytecode, String release, String compilerTarget) {
        if (!isBlank(targetBytecode)) {
            return targetBytecode;
        } else if (!isBlank(release)) {
            return GroovyCompiler.translateJavacTargetToTargetBytecode(release);
        } else if (!isBlank(compilerTarget)) {
            return GroovyCompiler.translateJavacTargetToTargetBytecode(compilerTarget);
        }
        return null;
    }

    protected String resolveTargetBytecode(String targetBytecode) {
        return resolveTargetBytecode(targetBytecode, getMavenProperty(MAVEN_COMPILER_RELEASE), getMavenProperty(MAVEN_COMPILER_TARGET));
    }

    private String getMavenProperty(String propertyName) {
        String propertyValue = getProperty(session != null ? session.getUserProperties() : null, propertyName);
        if (!isBlank(propertyValue)) {
            return propertyValue;
        }
        propertyValue = getProperty(session != null ? session.getSystemProperties() : null, propertyName);
        if (!isBlank(propertyValue)) {
            return propertyValue;
        }
        return getProperty(project != null ? project.getProperties() : null, propertyName);
    }

    private static String getProperty(Properties properties, String propertyName) {
        return properties != null ? properties.getProperty(propertyName) : null;
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    /**
     * Instantiate a ClassWrangler.
     *
     * @param classpath        the classpath to load onto a new classloader (if includeClasspath is <code>PROJECT_ONLY</code>)
     * @param includeClasspath whether to use a shared classloader that includes both the project classpath and plugin classpath.
     * @throws MalformedURLException when a classpath element provides a malformed URL
     */
    protected void setupClassWrangler(List<?> classpath, IncludeClasspath includeClasspath) throws MalformedURLException {
        if (IncludeClasspath.PROJECT_ONLY.equals(includeClasspath)) {
            getLog().info("Using isolated classloader, without GMavenPlus classpath.");
            classWrangler = new ClassWrangler(classpath, ClassLoader.getSystemClassLoader(), getLog());
        } else if (IncludeClasspath.PROJECT_AND_PLUGIN.equals(includeClasspath)) {
            getLog().info("Using plugin classloader, includes GMavenPlus and project classpath.");
            classWrangler = new ClassWrangler(classpath, getClass().getClassLoader(), getLog());
        } else {
            getLog().info("Using plugin classloader, includes GMavenPlus classpath, but not project classpath.");
            classWrangler = new ClassWrangler(emptyList(), getClass().getClassLoader(), getLog());
        }
    }

    protected String resolveJavaExecutable(Toolchain toolchain) {
        if (toolchain == null) {
            return null;
        }
        String executable = toolchain.findTool("java");
        if (isBlank(executable)) {
            getLog().warn("Unable to find 'java' executable for toolchain. Falling back to in-process execution.");
            return null;
        }
        return executable;
    }

    protected void addJavaOptions(Map<String, String> options, String executable) {
        if (executable == null) {
            options.put("javaHome", System.getProperty("java.home"));
            options.put("javaVersion", System.getProperty("java.version"));
        } else {
            options.put("toolchainJava", executable);
        }
    }

    protected IncrementalBuildTracker createIncrementalBuildTracker(File outputDirectory) {
        String goal = mojoExecution != null && mojoExecution.getMojoDescriptor() != null
                ? mojoExecution.getMojoDescriptor().getGoal()
                : getClass().getSimpleName();
        String executionId = mojoExecution != null && mojoExecution.getExecutionId() != null
                ? mojoExecution.getExecutionId()
                : "default";
        return createIncrementalBuildTracker(outputDirectory, goal, executionId, false);
    }

    protected IncrementalBuildTracker createIncrementalBuildTracker(File outputDirectory, String goal, String executionId,
                                                                     boolean includeResources) {
        File buildDirectory = project != null && project.getBuild() != null && project.getBuild().getDirectory() != null
                ? new File(project.getBuild().getDirectory())
                : null;
        String pluginArtifactId = pluginDescriptor != null && pluginDescriptor.getArtifactId() != null
                ? pluginDescriptor.getArtifactId()
                : (mojoExecution != null && mojoExecution.getMojoDescriptor() != null && mojoExecution.getMojoDescriptor().getPluginDescriptor() != null
                ? mojoExecution.getMojoDescriptor().getPluginDescriptor().getArtifactId()
                : "gmavenplus-plugin");
        return new IncrementalBuildTracker(buildDirectory, pluginArtifactId, goal, executionId, outputDirectory, getLog(), includeResources);
    }

    protected List<?> getEffectiveIncrementalClasspath(List<?> projectClasspath, IncludeClasspath includeClasspath) {
        List<Object> effectiveClasspath = new ArrayList<>();
        if (!IncludeClasspath.PLUGIN_ONLY.equals(includeClasspath) && projectClasspath != null) {
            effectiveClasspath.addAll(projectClasspath);
        }
        if (IncludeClasspath.PLUGIN_ONLY.equals(includeClasspath) || IncludeClasspath.PROJECT_AND_PLUGIN.equals(includeClasspath)) {
            List<Artifact> resolvedPluginArtifacts = pluginArtifacts != null
                    ? pluginArtifacts
                    : (pluginDescriptor != null ? pluginDescriptor.getArtifacts() : null);
            if (resolvedPluginArtifacts != null) {
                for (Artifact artifact : resolvedPluginArtifacts) {
                    if (artifact != null && artifact.getFile() != null) {
                        effectiveClasspath.add(artifact.getFile());
                    }
                }
            }
        }
        return effectiveClasspath;
    }

    /**
     * Closes the current ClassWrangler (if initialized), releasing classloader resources and restoring the thread context classloader.
     */
    protected void closeClassWrangler() {
        if (classWrangler != null) {
            try {
                classWrangler.close();
            } catch (IOException e) {
                getLog().warn("Unable to close classloader.", e);
            } finally {
                classWrangler = null;
            }
        }
    }

    /**
     * Unwraps nested {@link InvocationTargetException} wrappers to expose the underlying cause.
     *
     * @param e the {@link InvocationTargetException} to unwrap
     * @return the underlying cause, or {@code e} itself if it has no cause
     */
    protected static Throwable unwrapInvocationTargetException(final InvocationTargetException e) {
        Throwable cause = e;
        while (cause instanceof InvocationTargetException && cause.getCause() != null) {
            cause = cause.getCause();
        }
        return cause;
    }

}
