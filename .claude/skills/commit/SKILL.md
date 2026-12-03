---
name: commit
description: Crée un commit git du projet task-api selon la convention du CLAUDE.md (CLD-NNN incrémenté, description de 15 caractères max), après avoir vérifié que les tests passent. À lancer par l'utilisateur avec /commit.
argument-hint: "[description souhaitée (15 car. max) et/ou fichiers à inclure — vide = tout le travail en cours]"
disable-model-invocation: true
allowed-tools: Read, Grep, Glob, AskUserQuestion, Bash(git status*), Bash(git diff*), Bash(git log*), Bash(git branch*), Bash(git rev-parse*), Bash(git add*), Bash(git commit*), Bash(./mvnw test*), Bash(./mvnw -q test*)
---

# commit

Crée **un seul commit local** conforme aux conventions de task-api. Ne pousse jamais (`git push` interdit), ne réécrit jamais l'historique (pas de `--amend`, `rebase`, `reset`), ne contourne jamais les hooks (`--no-verify` interdit).

Demande de l'utilisateur : `$ARGUMENTS` (vide = tout le travail en cours).

## 1. Les tests d'abord

Lance `./mvnw test`. S'il y a un échec ou une erreur : **arrête-toi**, montre les tests en échec et ne commite pas.

## 2. Ce qui part dans le commit

1. `git status --short` et `git diff` (plus `git diff --cached` si des fichiers sont déjà indexés) : lis réellement les changements, ne te contente pas des noms de fichiers.
2. Choisis les fichiers à indexer, **un par un** (`git add <chemin>`, jamais `git add -A` ni `git add .`) :
   - Si `$ARGUMENTS` cite des fichiers ou un sujet, ne prends que ceux-là.
   - N'indexe **jamais** : `.env`, fichiers de secrets ou de mots de passe, `.claude/settings.local.json`, `target/`, `.idea/`, fichiers `*.iml`. N'ouvre pas `.env` pour vérifier.
   - Fichier non suivi inattendu (pas lié au travail en cours) : ne l'indexe pas, signale-le.
3. Si les changements mélangent plusieurs sujets sans rapport, signale-le et propose de faire plusieurs commits (un appel à /commit par sujet).

## 3. Le message

Format exact, sur une ligne, suivi d'une ligne vide et du trailer :

```
CLD-NNN: <description>

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>
```

- **Numéro** : prends le dernier `CLD-NNN` de l'historique et ajoute 1, sur 3 chiffres.
  ```bash
  git log --format=%s | grep -oE '^CLD-[0-9]{3}' | head -1
  ```
  `CLD-003` → `CLD-004` ; aucun commit `CLD-` → `CLD-001`.
- **Description** : en anglais, à l'impératif, comme l'historique (`Init API + DTO`, `Paginate tasks`, `Add TaskMapper`). Elle résume **fidèlement** le changement principal, en **15 caractères maximum, espaces compris** (le préfixe `CLD-NNN: ` ne compte pas). Si `$ARGUMENTS` propose une description, utilise-la si elle est fidèle et tient en 15 caractères ; sinon, dis pourquoi et propose une alternative.
- Compte les caractères avec une commande, pas à l'œil :
  ```bash
  printf '%s' "<description>" | wc -m
  ```

## 4. Validation par l'utilisateur

Avant de commiter, montre en une fois : la branche courante (`git branch --show-current`), la liste des fichiers indexés, le message complet et le nombre de caractères de la description. Demande la confirmation avec AskUserQuestion (options : « Commiter », « Changer la description », « Annuler »). Ne commite qu'après « Commiter ».

## 5. Commit

```bash
git commit -F - <<'EOF'
CLD-NNN: <description>

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>
EOF
```

Puis `git log --oneline -1` et `git status --short` : confirme le hash et le message, et indique ce qui reste non commité. Si le commit échoue (hook, rien d'indexé...), montre l'erreur et ne tente pas de la contourner.
