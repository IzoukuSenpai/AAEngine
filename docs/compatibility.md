# Compatibilité avec les autres plugins

AAEngine n'embarque aucune classe dans le paquet d'un autre plugin et ne déclare aucun `provides` au nom d'un autre plugin. Il ne s'annonce jamais à la place d'un autre plugin et ne remplace aucun plugin existant de façon transparente.

La compatibilité passe par trois voies.

## a. L'API et les événements d'AAEngine

Les plugins tiers qui veulent utiliser le contenu d'AAEngine s'appuient sur son API publique (`engine-api`, voir la section 29 de la [spécification](../SPECIFICATION.md)) et sur ses événements (section 31). Cette API est la seule surface stable : les classes internes ne sont pas exposées.

## b. Le convertisseur de configuration

Un convertisseur de configuration est prévu (section 41 de la spécification). **Il n'est pas encore implémenté.**

Il lit les fichiers YAML et les ressources qu'un serveur possède déjà dans ses propres dossiers, selon les formats décrits dans la documentation publique des plugins de contenu existants, et écrit le format AAEngine. Il produit un rapport de ce qui n'a pas pu être converti.

Règles de sécurité prévues :

- chemins confinés au dossier du serveur ;
- limites de taille et de nombre de fichiers ;
- aucun téléchargement ;
- mode simulation par défaut ;
- rien n'est écrasé : la sortie va dans un dossier dédié et les fichiers existants sont conservés.

Il n'inspecte aucun jar et ne dépend pas du code des plugins sources.

## c. Intégrations par l'API publique des plugins tiers

Les intégrations avec d'autres plugins (protection de territoires, WorldEdit, PlaceholderAPI, ModelEngine, etc.) sont écrites contre l'API publique de chacun et isolées dans des modules `integration-*`. La liste envisagée figure à la section 2.1 de la spécification. Aucune n'est implémentée à ce jour.

Un plugin qui ne propose pas d'intégration avec AAEngine doit passer par la voie (a).
