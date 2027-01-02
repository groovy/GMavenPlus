File rootSite = new File(basedir, 'target/site')
assert new File(rootSite, 'aggregate-gapidocs/index.html').isFile()
assert new File(rootSite, 'aggregate-testgapidocs/index.html').isFile()
assert ['index.html', 'overview-summary.html'].any { name ->
    File page = new File(rootSite, "aggregate-gapidocs/$name")
    page.isFile() && page.text.contains('Aggregated Site API documentation')
}
assert new File(rootSite, 'aggregate-gapidocs/example/a/SiteModuleAGroovy.html').text.contains('Site Module A Groovy documentation marker')
assert new File(rootSite, 'aggregate-gapidocs/example/a/SiteModuleAJava.html').text.contains('Site Module A Java documentation marker')
assert new File(rootSite, 'aggregate-gapidocs/example/b/SiteModuleBGroovy.html').text.contains('Site Module B Groovy documentation marker')
assert !new File(rootSite, 'aggregate-gapidocs/example/a/SiteModuleATestGroovy.html').exists()

assert new File(rootSite, 'aggregate-testgapidocs/example/a/SiteModuleATestGroovy.html').text.contains('Site Module A Test Groovy documentation marker')
assert new File(rootSite, 'aggregate-testgapidocs/example/b/SiteModuleBTestGroovy.html').text.contains('Site Module B Test Groovy documentation marker')

String rootReports = new File(rootSite, 'project-reports.html').text
assert rootReports.contains('href="aggregate-gapidocs/index.html"')
assert rootReports.contains('href="aggregate-testgapidocs/index.html"')
assert rootReports.contains('Aggregated Groovydoc')
assert rootReports.contains('Aggregated Test Groovydoc')

assert !new File(basedir, 'module-a/target/site/aggregate-gapidocs').exists()
assert !new File(basedir, 'module-a/target/site/aggregate-testgapidocs').exists()
assert !new File(basedir, 'module-b/target/site/aggregate-gapidocs').exists()
assert !new File(basedir, 'module-b/target/site/aggregate-testgapidocs').exists()
return true
