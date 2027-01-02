package org.codehaus.gmavenplus;

import org.junit.Assert;
import org.junit.Test;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;


public class TheTest {

    @Test
    public void test() throws Exception {
        File output = new File("target/scriptClasspath.txt");
        Assert.assertTrue(output.exists());
        try (BufferedReader reader = new BufferedReader(new FileReader(output))) {
            Assert.assertEquals("dir-helper+file-helper+url-helper", reader.readLine());
        }
    }

}
