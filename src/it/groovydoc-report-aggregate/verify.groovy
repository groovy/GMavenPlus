File rootSite = new File(basedir, 'target/site')
assert new File(rootSite, 'gapidocs/index.html').isFile()
assert new File(rootSite, 'testgapidocs/index.html').isFile()
assert new File(rootSite, 'gapidocs/index.html').text.contains('Aggregated Site API documentation')
assert new File(rootSite, 'gapidocs/example/a/SiteModuleAGroovy.html').text.contains('Site Module A Groovy documentation marker')
assert new File(rootSite, 'gapidocs/example/a/SiteModuleAJava.html').text.contains('Site Module A Java documentation marker')
assert new File(rootSite, 'gapidocs/example/b/SiteModuleBGroovy.html').text.contains('Site Module B Groovy documentation marker')
assert !new File(rootSite, 'gapidocs/example/a/SiteModuleATestGroovy.html').exists()

assert new File(rootSite, 'testgapidocs/example/a/SiteModuleATestGroovy.html').text.contains('Site Module A Test Groovy documentation marker')
assert new File(rootSite, 'testgapidocs/example/b/SiteModuleBTestGroovy.html').text.contains('Site Module B Test Groovy documentation marker')

String rootReports = new File(rootSite, 'project-reports.html').text
assert rootReports.contains('href="gapidocs/index.html"')
assert rootReports.contains('href="testgapidocs/index.html"')
assert rootReports.contains('Test Groovydoc')

assert !new File(basedir, 'module-a/target/site/gapidocs').exists()
assert !new File(basedir, 'module-a/target/site/testgapidocs').exists()
assert !new File(basedir, 'module-b/target/site/gapidocs').exists()
assert !new File(basedir, 'module-b/target/site/testgapidocs').exists()
return true
