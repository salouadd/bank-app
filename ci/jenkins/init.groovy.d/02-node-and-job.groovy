// Nœud intégré utilisable par le Jenkinsfile (label "local-ci", JDK de l'image) et job "neobank" créé s'il n'existe pas.
import hudson.model.ParametersDefinitionProperty
import hudson.model.StringParameterDefinition
import hudson.model.BooleanParameterDefinition
import hudson.plugins.git.BranchSpec
import hudson.plugins.git.GitSCM
import hudson.plugins.git.UserRemoteConfig
import hudson.slaves.EnvironmentVariablesNodeProperty
import jenkins.model.Jenkins
import org.jenkinsci.plugins.workflow.cps.CpsScmFlowDefinition
import org.jenkinsci.plugins.workflow.job.WorkflowJob

def jenkins = Jenkins.get()

jenkins.labelString = 'local-ci'
jenkins.numExecutors = 1   // un seul build à la fois : la machine n'a que 8 Go

def props = jenkins.globalNodeProperties
def envProp = props.get(EnvironmentVariablesNodeProperty)
if (envProp == null) {
    envProp = new EnvironmentVariablesNodeProperty()
    props.add(envProp)
}
envProp.envVars.put('CI_JAVA_HOME', System.getenv('JAVA_HOME') ?: '/opt/java/openjdk')

def repoUrl = System.getenv('NEOBANK_REPO_URL') ?: 'https://github.com/salouadd/bank-app.git'
def branch = System.getenv('NEOBANK_BRANCH') ?: 'main'

if (jenkins.getItem('neobank') == null) {
    def job = jenkins.createProject(WorkflowJob, 'neobank')
    def scm = new GitSCM([new UserRemoteConfig(repoUrl, null, null, null)],
            [new BranchSpec('*/${BRANCH}')], null, null, [])
    def definition = new CpsScmFlowDefinition(scm, 'Jenkinsfile')
    definition.lightweight = false
    job.definition = definition
    job.addProperty(new ParametersDefinitionProperty([
            new StringParameterDefinition('BRANCH', branch, 'Branche Git à construire'),
            new BooleanParameterDefinition('RUN_TESTS', true, 'Tests unitaires et d\'intégration'),
            new BooleanParameterDefinition('RUN_DAST', true, 'Pile de test + scan OWASP ZAP'),
    ]))
    job.save()
}
jenkins.save()
