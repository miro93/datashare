# DataShare — Guide utilisateur

DataShare sert à envoyer un fichier à quelqu'un grâce à un lien temporaire, sans pièce jointe
ni compte pour le destinataire. Ce guide s'adresse aux utilisateurs de l'application web ;
les apps Android et iOS fonctionnent de la même façon.

## Partager un fichier

1. Ouvrez DataShare et cliquez sur le bouton au centre de la page pour choisir un fichier.
   Un fichier peut faire jusqu'à **1 Go**.

   ![Accueil](guide/01-accueil.png)

2. Réglez les options, puis cliquez sur **Téléverser** :
   - **Mot de passe** (facultatif, 6 caractères minimum) : le destinataire devra le saisir.
     Transmettez-le-lui par un autre moyen que le lien (SMS, appel).
   - **Tags** (facultatif, si vous êtes connecté) : pour retrouver vos fichiers. Validez
     chaque tag avec Entrée.
   - **Expiration** : de 1 à 7 jours. Passé ce délai, le lien ne fonctionne plus et le fichier
     est effacé.

   ![Options du dépôt](guide/04-depot.png)

   Pendant l'envoi, une barre indique la progression, puis « Analyse du fichier… » pendant le
   contrôle antivirus. Si vous fermez ou rechargez la page à ce moment, le navigateur vous demande
   de confirmer, car l'envoi serait perdu.

3. Copiez le lien obtenu avec **Copier le lien** et envoyez-le à votre destinataire.

   ![Lien de téléchargement](guide/05-lien.png)

Chaque fichier est analysé par un antivirus avant d'être conservé. Un fichier infecté est
refusé, avec un message.

![Fichier bloqué par l'antivirus](guide/07-antivirus.png)

Sans compte, vous pouvez déposer un fichier et obtenir son lien. Le compte sert à retrouver
vos fichiers, à les supprimer et à les classer par tags.

## Télécharger un fichier reçu

Ouvrez le lien reçu. La page indique le nom du fichier, sa taille et sa date d'expiration.
Si le fichier est protégé, saisissez le mot de passe, puis cliquez sur **Télécharger**.

![Page de téléchargement](guide/08-telechargement.png)

| Message | Ce qu'il signifie |
|---|---|
| Mot de passe incorrect. | Vérifiez le mot de passe auprès de l'expéditeur. Après 5 essais faux, attendez 15 minutes. |
| Ce lien de téléchargement n'existe pas. | Le lien est mal copié, ou le fichier a été supprimé par son expéditeur. |
| Ce fichier n'est plus disponible en téléchargement car il a expiré. | La durée choisie par l'expéditeur est dépassée : demandez-lui un nouvel envoi. |

![Mot de passe incorrect](guide/09-mot-de-passe-incorrect.png)

## Créer un compte et se connecter

Cliquez sur **Se connecter**, puis sur **Créer un compte**. Le mot de passe doit faire au
moins 8 caractères, avec une majuscule, une minuscule, un chiffre et un caractère spécial ;
les mots de passe trop courants sont refusés.

![Création de compte](guide/03-inscription.png)

## Retrouver ses fichiers : Mon espace

Une fois connecté, **Mon espace** liste vos fichiers, du plus récent au plus ancien :

- les onglets **Tous**, **Actifs** et **Expiré** filtrent par état ;
- la liste **Tous les tags**, ou un clic sur un tag, filtre par tag ;
- **Tags** modifie les tags d'un fichier, **Accéder** ouvre sa page de téléchargement et
  **Supprimer** l'efface définitivement, après confirmation. Son lien cesse alors de
  fonctionner.

Un cadenas signale un fichier protégé par mot de passe. Un fichier expiré reste dans la liste
(onglet **Expiré**), mais son contenu est effacé.

![Mon espace](guide/06-mon-espace.png)

## Sur mobile

Les apps Android et iOS reprennent les mêmes écrans. Dans **Mon espace**, les actions d'un
fichier sont regroupées dans le menu **⋮**.

![Téléchargement sur mobile](guide/11-mobile-telechargement.png)
