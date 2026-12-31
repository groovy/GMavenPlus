package org.codehaus.gmavenplus.mojo;

import org.apache.maven.plugins.annotations.Component;
import org.apache.maven.plugins.annotations.Parameter;
import org.apache.maven.project.MavenProjectHelper;
import org.codehaus.gmavenplus.model.IncludeClasspath;

import java.lang.reflect.InvocationTargetException;
import java.util.Properties;

import static org.codehaus.gmavenplus.util.ReflectionUtils.findConstructor;
import static org.codehaus.gmavenplus.util.ReflectionUtils.invokeConstructor;


/**
 * The base tools mojo, which all tool mojos extend.
 * Note that it references the plugin classloader to pull in dependencies
 * Groovy didn't include (for things like Ant for AntBuilder, Ivy for @grab, and Jansi for Groovysh).
 * These dependencies are now optional and must be provided by the user if needed.
 * Note that using the <code>ant</code> property requires Java 8, as the included Ant version was compiled for Java 8.
 *
 * @author Keegan Witt
 */
public abstract class AbstractToolsMojo extends AbstractGroovyMojo {

    /**
     * Maven ProjectHelper to use in properties.
     *
     * @since 1.3
     */
    @Component
    protected MavenProjectHelper projectHelper;

    /**
     * Properties to make available in scripts as variables using the property name. By default will include
     * <dl>
     *   <dt>project</dt>
     *     <dd>A org.apache.maven.project.Project object of the current Maven project.</dd>
     *   <dt>session</dt>
     *     <dd>A org.apache.maven.execution.MavenSession object of the current Maven session.</dd>
     *   <dt>pluginArtifacts</dt>
     *     <dd>A list of org.apache.maven.artifact.Artifact objects of this plugin's artifacts.</dd>
     *   <dt>mojoExecution</dt>
     *     <dd>A org.apache.maven.plugin.MojoExecution object of this plugin's mojo execution.</dd>
     *   <dt>log</dt>
     *     <dd>A org.apache.maven.plugin.logging.Log object of Maven's log.</dd>
     *   <dt>ant</dt>
     *     <dd>A groovy.util.AntBuilder object (if groovy.ant.AntBuilder or groovy.util.AntBuilder is available).</dd>
     * </dl>
     * These can be overridden.
     *
     * @since 1.0-beta-3
     */
    @Parameter
    protected Properties properties = new Properties();

    /**
     * Whether to allow System.exit() to be used. Should not be set to <code>false</code> when using parallel
     * execution, as it isn't thread-safe.
     *
     * @since 1.2
     */
    @Parameter(defaultValue = "true")
    protected boolean allowSystemExits;

    /**
     * Whether to bind each property to a separate variable (otherwise binds properties to a single 'properties' variable).
     *
     * @since 1.2
     */
    @Parameter(defaultValue = "true")
    protected boolean bindPropertiesToSeparateVariables;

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
    @Parameter(defaultValue = "PROJECT_AND_PLUGIN")
    protected IncludeClasspath includeClasspath;

    /**
     * Whether to add all properties from <code>project.properties</code> into properties.
     *
     * @since 1.10.1
     */
    @Parameter(defaultValue = "false")
    protected boolean bindAllProjectProperties;

    /**
     * Whether to add user session properties from <code>session.userProperties</code> that override project properties
     * into properties. <code>bindAllSessionUserProperties</code> takes priority over this property if present. Has no
     * effect if <code>bindAllProjectProperties</code> is <code>false</code>.
     *
     * @since 1.10.1
     */
    @Parameter(defaultValue = "false")
    protected boolean bindSessionUserOverrideProperties;

    /**
     * Whether to add all properties from <code>session.userProperties</code> into properties. If both
     * <code>bindAllProjectProperties</code> and <code>bindAllSessionUserProperties</code> are specified, the session
     * properties will override the project properties, but it will also include properties not present in project
     * properties. To only include user session properties that are also in project properties, use
     * <code>bindSessionUserOverrideProperties</code>.
     *
     * @since 1.10.1
     */
    @Parameter(defaultValue = "false")
    protected boolean bindAllSessionUserProperties;

    /**
     * Initializes the properties field.
     */
    protected void initializeProperties() {
        if (project != null && !properties.containsKey("project")) {
            properties.put("project", project);
        }
        if (session != null && !properties.containsKey("session")) {
            properties.put("session", session);
        }
        if (pluginArtifacts != null && !properties.containsKey("pluginArtifacts")) {
            properties.put("pluginArtifacts", pluginArtifacts);
        }
        if (mojoExecution != null && !properties.containsKey("mojoExecution")) {
            properties.put("mojoExecution", mojoExecution);
        }
        if (!properties.containsKey("log")) {
            properties.put("log", getLog());
        }
        if (projectHelper != null && !properties.containsKey("projectHelper")) {
            properties.put("projectHelper", projectHelper);
        }
        initializeAnt();
        try {
            classWrangler.getClass("org.apache.tools.ant.Project");
        } catch (ClassNotFoundException | NoClassDefFoundError e) {
            logMissingAntDependency();
        }
        try {
            classWrangler.getClass("org.apache.ivy.Ivy");
        } catch (ClassNotFoundException | NoClassDefFoundError e) {
            logMissingIvyDependency();
        }
        if (bindSessionUserOverrideProperties && !bindAllProjectProperties) {
            getLog().warn("bindSessionUserOverrideProperties set without bindAllProjectProperties, ignoring.");
        }
        if (bindAllSessionUserProperties && bindSessionUserOverrideProperties) {
            getLog().warn("bindAllSessionUserProperties and bindSessionUserOverrideProperties both set, bindAllSessionUserProperties will take precedence.");
        }
        if (bindAllProjectProperties && project != null) {
            properties.putAll(project.getProperties());
        }
        if (session != null) {
            if (bindAllSessionUserProperties) {
                properties.putAll(session.getUserProperties());
            } else if (bindAllProjectProperties && bindSessionUserOverrideProperties && project != null) {
                for (Object key : project.getProperties().keySet()) {
                    if (session.getUserProperties().get(key) != null) {
                        properties.put(key, session.getUserProperties().get(key));
                    }
                }
            }
        }
    }

    /**
     * Initializes the 'ant' property if not already present.
     */
    protected void initializeAnt() {
        if (!properties.containsKey("ant")) {
            Object antBuilder = createAntBuilder();
            if (antBuilder != null) {
                properties.put("ant", antBuilder);
            }
        }
    }

    /**
     * Attempts to create a new AntBuilder object.
     *
     * @return a new AntBuilder object, or <code>null</code> if it couldn't be created
     */
    protected Object createAntBuilder() {
        Object antBuilder = null;
        try {
            antBuilder = invokeConstructor(findConstructor(classWrangler.getClass("groovy.ant.AntBuilder")));
        } catch (ClassNotFoundException e1) {
            getLog().debug("groovy.ant.AntBuilder not available, trying groovy.util.AntBuilder.");
            try {
                antBuilder = invokeConstructor(findConstructor(classWrangler.getClass("groovy.util.AntBuilder")));
            } catch (ClassNotFoundException e2) {
                logUnableToInitializeAntBuilder(e2);
            } catch (NoClassDefFoundError e2) {
                logMissingAntDependency();
            } catch (IllegalAccessException | InstantiationException | InvocationTargetException e2) {
                logUnableToInitializeAntBuilder(e2);
            }
        } catch (NoClassDefFoundError e) {
            logMissingAntDependency();
        } catch (IllegalAccessException | InstantiationException | InvocationTargetException e) {
            logUnableToInitializeAntBuilder(e);
        }

        return antBuilder;
    }

    /**
     * Logs errors that caused the 'ant' object to not be populated.
     *
     * @param e the exception causing the failure
     */
    protected void logUnableToInitializeAntBuilder(final Throwable e) {
        getLog().debug("Unable to initialize 'ant' with a new AntBuilder object. Is Groovy a dependency? If you are using Groovy >= 2.3.0-rc-1, remember to include groovy-ant as a dependency.");
    }

    /**
     * Logs that the Ant dependency is missing.
     */
    protected void logMissingAntDependency() {
        getLog().debug("Ant dependency was not found on the project or plugin classpath. If you use AntBuilder, you should add it as a runtime dependency.");
    }

    /**
     * Logs that the Ivy dependency is missing.
     */
    protected void logMissingIvyDependency() {
        getLog().debug("Ivy dependency was not found on the project or plugin classpath. If you use @Grab, you should add it as a runtime dependency.");
    }

}
