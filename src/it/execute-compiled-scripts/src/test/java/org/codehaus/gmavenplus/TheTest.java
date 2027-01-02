package org.codehaus.gmavenplus;

import org.junit.Assert;
import org.junit.Test;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;


public class TheTest {

    @Test
    public void test() throws Exception {
        File output = new File("target/compiledScripts.txt");
        Assert.assertTrue(output.exists());
        try (BufferedReader reader = new BufferedReader(new FileReader(output))) {
            Assert.assertEquals("project:gmavenplus-plugin-it-execute-compiled-scripts+url-helper", reader.readLine());
        }
    }

    @Test
    public void testPlainScriptBody() throws Exception {
        File output = new File("target/compiledScriptBody.txt");
        Assert.assertTrue(output.isFile());
        try (BufferedReader reader = new BufferedReader(new FileReader(output))) {
            Assert.assertEquals("project:gmavenplus-plugin-it-execute-compiled-scripts:script-body", reader.readLine());
        }
    }

}
