package org.codehaus.gmavenplus;

import org.junit.Assert;
import org.junit.Test;

import java.io.IOException;
import java.util.Enumeration;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;


public class SomeClassTest {

    @Test
    public void testGroovyDocExists() throws IOException {
        boolean foundGroovyClassDoc = false;
        boolean foundJavaClassDoc = false;
        boolean foundExtraRootJavaClassDoc = false;
        try (ZipFile zipFile = new ZipFile("target/gmavenplus-plugin-it-groovydoc-main-and-jar-testing-groovydoc.jar")) {
            Enumeration<? extends ZipEntry> e = zipFile.entries();
            while (e.hasMoreElements()) {
                ZipEntry entry = e.nextElement();
                String entryName = entry.getName();
                if ("org/codehaus/gmavenplus/SomeClass.html".equals(entryName)) {
                    foundGroovyClassDoc = true;
                } else if ("org/codehaus/gmavenplus/JavaClass.html".equals(entryName)) {
                    foundJavaClassDoc = true;
                } else if ("org/codehaus/gmavenplus/ExtraSourceRootJavaClass.html".equals(entryName)) {
                    foundExtraRootJavaClassDoc = true;
                }
            }
        }
        Assert.assertTrue("Expected Groovy class doc in JAR", foundGroovyClassDoc);
        Assert.assertTrue("Expected Java class doc in JAR", foundJavaClassDoc);
        Assert.assertTrue("Expected extra source root Java class doc in JAR", foundExtraRootJavaClassDoc);
    }

}
