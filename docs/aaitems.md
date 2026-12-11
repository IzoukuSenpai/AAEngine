# Utiliser AAEngine avec AAItems

Le [générateur facultatif de collections](https://github.com/IzoukuSenpai/AAItems/tree/main/tools/collection) produit les deux fichiers YAML depuis une source commune. Il s'exécute hors serveur. Le [guide des items](items.md) et le [guide du pack](pack.md) décrivent les formats natifs.

Pour l'exemple fourni, ajoutez `pack/assets/azur/textures/item/void_pickaxe.png` dans le dossier AAEngine et installez les deux fichiers générés dans les dossiers respectifs. Rechargez AAEngine avant AAItems. Vérifiez les références avec `/aae validate` puis compilez avec `/aae pack build`.

## Diagnostiquer un identifiant

Avec `azur:void_pickaxe` chargé, essayez `/aae give VotrePseudo azur:void_pickax`. L'erreur peut suggérer la bonne clé. Aucun objet n'est remis automatiquement. Si la valeur existe dans plusieurs espaces de noms, vérifiez l'espace proposé avant de relancer la commande.

La recherche utilise l'index trié du même instantané que la commande. Après la construction initiale de l'index, elle examine au plus 64 voisins de la valeur. Une faute éloignée peut donc ne produire aucune suggestion.

## Vérifier la compilation

La fusion parcourt les sources, les fichiers générés et les métadonnées dans cet ordre sans construire de listes concaténées. Le calcul des empreintes des sources et la vérification du ZIP restent actifs. Un second build sans changement doit réutiliser le pack. Un changement de texture doit invalider le cache. Vérifiez aussi qu'un conflit de fichiers laisse le dernier ZIP valide en place.
