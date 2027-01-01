package org.codehaus.gmavenplus.mojo;

import org.apache.maven.model.Build;
import org.apache.maven.project.MavenProject;
import org.apache.maven.project.MavenProjectHelper;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.file.Files;

import static org.mockito.Mockito.*;

public class GroovyDocJarMojoTest {
    @Rule
    public TemporaryFolder temp = new TemporaryFolder();

    @Test
    public void attachesArchiveEvenWhenHtmlIsCurrent() throws Exception {
        GroovyDocJarMojo mojo = spy(new GroovyDocJarMojo());
        MavenProjectHelper helper = mock(MavenProjectHelper.class);
        inject(mojo, "projectHelper", helper);
        inject(mojo, "classifier", "groovydoc");
        inject(mojo, "artifactType", "javadoc");
        mojo.project = new MavenProject();
        mojo.project.setFile(temp.newFile("pom.xml"));
        Build build = new Build();
        build.setDirectory(temp.newFolder("target").getPath());
        build.setOutputDirectory(new File(build.getDirectory(), "classes").getPath());
        mojo.project.setBuild(build);
        mojo.attach = mojo.invokeGroovyDoc = mojo.useIncrementalGroovyDoc = true;
        mojo.windowTitle = mojo.docTitle = mojo.footer = mojo.header = "";
        mojo.scope = "public";
        mojo.groovyDocOutputDirectory = temp.newFolder("docs");
        File jar = temp.newFile("docs.jar");
        File source = temp.newFolder("src", "main", "groovy");
        Files.write(new File(source, "Example.groovy").toPath(), new byte[]{1});
        doReturn(jar).when(mojo).generateArchive(any(), anyString());
        doAnswer(invocation -> {
            Files.write(new File(mojo.groovyDocOutputDirectory, "index.html").toPath(), new byte[]{1});
            return true;
        }).when(mojo).performInProcessGroovyDocGeneration(any());
        mojo.execute();
        mojo.execute();
        verify(mojo).performInProcessGroovyDocGeneration(any());
        verify(mojo, times(2)).generateArchive(any(), anyString());
        verify(helper, times(2)).attachArtifact(mojo.project, "javadoc", "groovydoc", jar);
    }

    private void inject(GroovyDocJarMojo mojo, String name, Object value) throws Exception {
        Field field = GroovyDocJarMojo.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(mojo, value);
    }
}
