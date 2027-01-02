package org.codehaus.gmavenplus.util;

import org.apache.maven.plugin.logging.Log;
import org.apache.maven.plugin.logging.SystemStreamLog;
import org.codehaus.gmavenplus.model.GroovyCompileConfiguration;
import org.codehaus.gmavenplus.model.GroovyDocConfiguration;
import org.codehaus.gmavenplus.model.GroovyStubConfiguration;

import java.io.ObjectInputStream;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Collections;
import java.util.List;

/**
 * Main class to be executed in a forked process for Groovy compilation.
 *
 * @author Keegan Witt
 */
public class ForkedGroovyCompiler {

    public static final int SKIPPED = 2;

    public static void main(String[] args) {
        int exitCode = run(args);
        if (exitCode != 0) {
            System.exit(exitCode);
        }
    }

    static int run(String[] args) {
        if (args.length != 1) {
            System.err.println("Usage: java " + ForkedGroovyCompiler.class.getName() + " <configuration-file>");
            return 1;
        }

        String configFilePath = args[0];
        Log log = new SystemStreamLog();
        try (ObjectInputStream ois = new ObjectInputStream(Files.newInputStream(Paths.get(configFilePath)))) {
            Object configuration = ois.readObject();

            List<?> classpath = Collections.emptyList();
            org.codehaus.gmavenplus.model.IncludeClasspath includeClasspath = null;

            if (configuration instanceof GroovyCompileConfiguration) {
                classpath = ((GroovyCompileConfiguration) configuration).getClasspath();
                includeClasspath = ((GroovyCompileConfiguration) configuration).getIncludeClasspath();
            } else if (configuration instanceof GroovyStubConfiguration) {
                classpath = ((GroovyStubConfiguration) configuration).getClasspath();
                includeClasspath = ((GroovyStubConfiguration) configuration).getIncludeClasspath();
            } else if (configuration instanceof GroovyDocConfiguration) {
                classpath = ((GroovyDocConfiguration) configuration).getClasspath();
                includeClasspath = ((GroovyDocConfiguration) configuration).getIncludeClasspath();
            }

            ClassLoader parent = ClassLoader.getSystemClassLoader();
            if (includeClasspath != null && includeClasspath.name().equals("PROJECT_ONLY")) {
                try {
                    java.lang.reflect.Method getPlatformClassLoader = ClassLoader.class.getMethod("getPlatformClassLoader");
                    parent = (ClassLoader) getPlatformClassLoader.invoke(null);
                } catch (Exception e) {
                    parent = null;
                }
            }

            List<?> finalClasspath = classpath != null ? classpath : Collections.emptyList();
            if (includeClasspath != null && includeClasspath.name().equals("PLUGIN_ONLY")) {
                finalClasspath = Collections.emptyList();
            }

            try (ClassWrangler classWrangler = new ClassWrangler(finalClasspath, parent, log)) {
                GroovyCompiler compiler = new GroovyCompiler(classWrangler, log);

                if (configuration instanceof GroovyCompileConfiguration) {
                    if (!compiler.compileIfSupported((GroovyCompileConfiguration) configuration)) {
                        return SKIPPED;
                    }
                } else if (configuration instanceof GroovyStubConfiguration) {
                    if (!compiler.generateStubsIfSupported((GroovyStubConfiguration) configuration)) {
                        return SKIPPED;
                    }
                } else if (configuration instanceof GroovyDocConfiguration) {
                    if (!compiler.generateGroovyDocIfSupported((GroovyDocConfiguration) configuration)) {
                        return SKIPPED;
                    }
                } else {
                    throw new IllegalArgumentException("Unknown configuration type: " + configuration.getClass().getName());
                }
            }
            return 0;
        } catch (Exception e) {
            log.error(e);
            return 1;
        }
    }
}
