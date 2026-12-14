// Premier démarrage : un compte admin (mot de passe = JENKINS_ADMIN_PASSWORD, jamais dans le dépôt) et
// l'interdiction de tout accès anonyme. Sans ce script, Jenkins démarrerait sans authentification.
import hudson.security.FullControlOnceLoggedInAuthorizationStrategy
import hudson.security.HudsonPrivateSecurityRealm
import jenkins.model.Jenkins

def jenkins = Jenkins.get()
def password = System.getenv('JENKINS_ADMIN_PASSWORD')

if (!(jenkins.securityRealm instanceof HudsonPrivateSecurityRealm)) {
    if (!password || password.length() < 12) {
        throw new IllegalStateException('JENKINS_ADMIN_PASSWORD (12 caractères minimum) est obligatoire au premier démarrage')
    }
    def realm = new HudsonPrivateSecurityRealm(false)   // pas d'inscription libre
    realm.createAccount('admin', password)
    jenkins.securityRealm = realm

    def strategy = new FullControlOnceLoggedInAuthorizationStrategy()
    strategy.allowAnonymousRead = false
    jenkins.authorizationStrategy = strategy
    jenkins.save()
}
