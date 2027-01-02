File targetDir = new File(project.build.directory)
targetDir.mkdirs()
new File(targetDir, 'console-proof.txt').text = "${project.artifactId}:${ant != null}"
