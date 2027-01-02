assert session.projects.contains(project)
log.info('Running the compiled script body')
def message = "${helperPrefix}:${project.artifactId}:script-body"
println message
new File(project.build.directory, 'compiledScriptBody.txt').text = message
