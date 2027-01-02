import java.util.jar.JarFile

File mainDocs = new File(basedir, 'target/gapidocs')
File testDocs = new File(basedir, 'target/testgapidocs')

assert new File(mainDocs, 'index.html').isFile()
assert ['index.html', 'overview-summary.html'].any { name ->
    File page = new File(mainDocs, name)
    page.isFile() && page.text.contains('Aggregated API Documentation')
}
assert new File(mainDocs, 'example/a/ModuleAGroovy.html').text.contains('Module A Groovy documentation marker')
assert new File(mainDocs, 'example/a/ModuleAJava.html').text.contains('Module A Java documentation marker')
assert new File(mainDocs, 'example/b/ModuleBGroovy.html').text.contains('Module B Groovy documentation marker')
assert new File(mainDocs, 'example/b/ModuleBJava.html').text.contains('Module B Java documentation marker')
assert !new File(mainDocs, 'example/a/ModuleATestGroovy.html').exists()

assert new File(testDocs, 'index.html').isFile()
assert new File(testDocs, 'example/a/ModuleATestGroovy.html').text.contains('Module A Test Groovy documentation marker')
assert new File(testDocs, 'example/b/ModuleBTestGroovy.html').text.contains('Module B Test Groovy documentation marker')
assert !new File(testDocs, 'example/a/ModuleAGroovy.html').exists()

File mainJar = new File(basedir, 'target/gmavenplus-plugin-it-groovydoc-aggregate-and-jar-testing-groovydoc.jar')
File testJar = new File(basedir, 'target/gmavenplus-plugin-it-groovydoc-aggregate-and-jar-testing-test-groovydoc.jar')
assert mainJar.isFile()
assert testJar.isFile()

new JarFile(mainJar).withCloseable { jar ->
    assert jar.getEntry('index.html') != null
    assert jar.getEntry('example/a/ModuleAGroovy.html') != null
    assert jar.getEntry('example/b/ModuleBJava.html') != null
    assert jar.getEntry('example/shared/TypeA.html') != null
    assert jar.getEntry('example/shared/TypeB.html') != null
}
new JarFile(testJar).withCloseable { jar ->
    assert jar.getEntry('index.html') != null
    assert jar.getEntry('example/a/ModuleATestGroovy.html') != null
    assert jar.getEntry('example/b/ModuleBTestGroovy.html') != null
    assert jar.getEntry('example/shared/TestTypeA.html') != null
    assert jar.getEntry('example/shared/TestTypeB.html') != null
}

assert !new File(basedir, 'module-a/target/gapidocs').exists()
assert !new File(basedir, 'module-b/target/gapidocs').exists()
new File(mainDocs, 'custom.txt').text = 'User content'
return true
