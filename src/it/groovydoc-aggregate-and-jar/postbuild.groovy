import java.util.jar.JarFile

File mainDocs = new File(basedir, 'target/gapidocs')
File testDocs = new File(basedir, 'target/testgapidocs')
assert new File(mainDocs, 'custom.txt').text == 'User content'
assert !new File(mainDocs, 'example/b/ModuleBGroovy.html').exists()
assert !new File(mainDocs, 'example/b/ModuleBJava.html').exists()
assert !new File(testDocs, 'example/b/ModuleBTestGroovy.html').exists()

new JarFile(new File(basedir, 'target/partial-groovydoc.jar')).withCloseable { jar ->
    assert jar.getEntry('example/a/ModuleAGroovy.html') != null
    assert jar.getEntry('example/shared/TypeA.html') != null
    assert jar.getEntry('example/shared/TypeB.html') == null
    assert !jar.entries().any { it.name.startsWith('example/b/') }
}
new JarFile(new File(basedir, 'target/partial-test-groovydoc.jar')).withCloseable { jar ->
    assert jar.getEntry('example/a/ModuleATestGroovy.html') != null
    assert jar.getEntry('example/shared/TestTypeA.html') != null
    assert jar.getEntry('example/shared/TestTypeB.html') == null
    assert !jar.entries().any { it.name.startsWith('example/b/') }
}
assert !new File(basedir, 'target/empty-reactor-groovydoc.jar').exists()
assert !new File(basedir, 'target/empty-reactor-test-groovydoc.jar').exists()
return true
