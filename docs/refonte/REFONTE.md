# Refonte d'AAEngine

Document de cadrage issu du traçage du 08/12/2026. Projet AzurHOSTS. Il complète `docs/refonte/REFONTE.md` du dépôt AAItems.

## 1. Le constat

- **Le vrai code n'est pas sur `main`.** `main` est un squelette de 542 lignes. Le travail réel (environ 10 800 lignes, dont 3 080 de tests : items, compilateur de pack, plugin Paper, commandes) est sur `feat/pack-pipeline`, non fusionnée et à l'arrêt depuis le 28/10/2026.
- **13 modules pour 5 qui contiennent du code.** Huit modules sont un objet vide avec une constante (blocks, fonts, furniture, integrations, mechanics, recipes, testkit, version-common).
- **Une spécification de 2 610 lignes** (aujourd'hui `SPECIFICATION.md`, 2 418 lignes après rebase) qui promet 17 domaines, 22 intégrations et 8 ponts de version, et se contredit sur le format (un `id:` par fichier ou un bloc `items:`, `furniture:` à la racine ou sous `mechanics`, `roof` ou `ceiling`).
- **Un doublon avec AAItems.** La spec prévoit des "mechanics" de gameplay (récolte, fonte, réparation, lié à l'âme, effets d'armure, commandes) alors qu'AAItems possède déjà un moteur d'abilities complet et testé.
- **Blocs, armures, meubles, glyphes : rien n'est implémenté.** Seuls les items et le pack existent.

## 2. Origine de la spécification : réglé le 08/12/2026

La spec d'origine s'appuyait sur l'analyse du binaire d'un plugin tiers et prévoyait une façade s'annonçant à sa place, en contradiction avec `CONTRIBUTING.md`. Sur décision du propriétaire, elle a été rebasée (branche `refonte/cadrage`, non commité) :

- `AAENGINE_RECONSTRUCTION.md` devient `SPECIFICATION.md`. Sa section 1 liste les seules sources admises : format de pack et Data Components de Minecraft, API Paper, documentation publique des plugins existants, essais sur un serveur de test.
- Les correspondances avec les classes et structures internes d'un autre produit sont supprimées, et la section 59 devient une liste de points de conception ouverts.
- La façade est abandonnée. `docs/compatibility.md` décrit trois voies : l'API et les événements d'AAEngine, un convertisseur de configuration (prévu, non implémenté) qui lit les fichiers YAML qu'un serveur possède déjà, et des intégrations écrites contre l'API publique des plugins tiers.
- La règle est reprise dans le README, `CONTRIBUTING.md` et les modèles de PR et d'issue.

Aucune ligne de code n'a été identifiée comme copiée. Restent à aligner sur la frontière de la section 3.1 : la liste des mécaniques de gameplay de la section 9 de la spec, le gabarit d'item de la section 47 (`mechanics.soulbound`) et le module `engine-mechanics` encore cité dans les arborescences des sections 4 et 61. La branche distante `docs/itemsadder-compat`, non fusionnée, est à relire avec la même règle.

## 3. Cible

### 3.1 Frontière avec AAItems (décision actée côté AAItems)

> AAEngine fabrique le contenu : ce qu'on voit et ce qui existe dans le monde. AAItems lui donne un comportement.

| Sujet | AAEngine | AAItems |
|---|---|---|
| Modèle, texture, pack de ressources | Oui | Non |
| Item : matériau de base, modèle, équipement visuel | Oui | Lit la définition via l'API |
| Bloc custom : pose, casse, dureté, drop de base | Oui | Réagit aux événements |
| Meuble : pose, rotation, assise, hitbox | Oui | Réagit aux événements |
| Glyphes et polices | Oui | Les utilise dans la lore |
| Nom, lore générée, rareté, durabilité, état | Non | Oui |
| Capacités, conditions, effets, économie | Non | Oui |

Conséquence : le module `engine-mechanics` disparaît. Les seules "mécaniques" d'AAEngine sont celles qui sont physiques et propres au contenu (un bloc se casse, un meuble s'assoit). Tout le reste s'exprime par des événements qu'AAItems consomme.

### 3.2 Un configurateur, deux fichiers, un seul id

```yaml
# plugins/AAEngine/content/epee_foret.yml : ce qu'on voit
epee_foret:
  material: netherite_sword
  model: textures/epee_foret.png      # modèle généré depuis la texture
```

```yaml
# plugins/AAItems/items/epee_foret.yml : ce que ça fait
epee_foret:                           # même id, base: implicite
  name: "<green>Épée de la forêt"
  rarity: rare
  abilities: [soin_au_kill]
```

Une seule forme par type de contenu (item, armure, bloc, meuble), tranchée dans la spec avant d'être codée, avec le même style de clés que dans AAItems.

### 3.3 Structure

Cinq modules, ceux qui contiennent du code : `engine-api`, `engine-core`, `engine-items`, `engine-pack`, `engine-paper`. Un module `engine-blocks` ou `engine-furniture` n'est créé qu'avec son premier code réel.

Fait le 08/12/2026 sur la branche `refonte/cadrage` (non commité) : les huit modules vides et `kotlinx.coroutines` (embarqué, jamais importé) sont retirés. Build vert, 136 tests, jar passé de 4,77 Mo à 3,12 Mo.

### 3.4 Contrat d'API à stabiliser avant qu'AAItems s'y appuie davantage

- `paper-plugin.yml` déclare `folia-supported: true` et le code utilise bien les schedulers de région et d'entité, mais la KDoc de l'API dit "thread principal" et aucun test Folia n'existe. À trancher : soit préciser le contrat de thread dans l'API et tester sur Folia, soit ne plus l'annoncer tant que ce n'est pas vu en jeu.
- `AAEngineProvider.install` et `uninstall` sont publics : un autre plugin peut prendre la place. Les restreindre.
- Documenter quand part l'événement de contenu chargé et ce que garantit `isContentLoaded`.

## 4. Plan

| Étape | Contenu | Critère de fin |
|---|---|---|
| 0. Rapatrier | Fusionner `feat/pack-pipeline` dans `main` après un build vert | `main` contient le vrai code |
| 1. Alléger | Retirer les 8 modules vides et la dépendance inutile (fait), rebaser la spec (fait, section 2), corriger le contrat d'API (3.4) | Build vert, 5 modules |
| 2. Preuve en jeu | Un item texturé visible sur un serveur Paper 26.2, pack servi et accepté par le client | Captures dans `captures/` |
| 3. Armures | Assets d'équipement et composant `equippable` | Une armure texturée portée en jeu |
| 4. Glyphes | Polices et glyphes, déjà attendus par AAItems | Un glyphe affiché dans une lore AAItems |
| 5. Blocs | Un seul backend d'abord, événements de pose et de casse | Un bloc posé, cassé, protégé par WorldGuard |
| 6. Meubles | Entités d'affichage, hitbox, assise | Un meuble posé et utilisable |
| 7. Frontière AAItems | Id partagé, `base:` implicite, déclencheurs de blocs custom côté AAItems | Un item défini dans les deux plugins fonctionne de bout en bout |

Les intégrations tierces, ponts de version, stockage S3 et obfuscation du pack sortent du plan tant que les étapes 2 à 6 ne sont pas vues en jeu.

---

*Developped by AzurHOSTS.com and powered by AzurWare.fr.*
