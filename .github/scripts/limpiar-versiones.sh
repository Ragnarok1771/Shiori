#!/usr/bin/env bash
# Deja una sola versión pública: la marcada como «Latest» en GitHub. Las demás no se borran: pasan a
# borrador, que solo ve el propietario del repositorio. Se conservan con su APK y su etiqueta, el
# actualizador de la app no las ve y se pueden volver a publicar desde GitHub. Con SIMULAR=1 solo dice qué haría.
set -euo pipefail
REPO="${GITHUB_REPOSITORY:?}"
ultima=$(gh api "repos/$REPO/releases/latest" --jq .id)
echo "Se queda publicada: $(gh api "repos/$REPO/releases/$ultima" --jq .tag_name)"
gh api --paginate "repos/$REPO/releases?per_page=100" --jq ".[] | select(.draft == false and .id != $ultima) | \"\(.id) \(.tag_name)\"" |
while read -r id tag; do
  echo "Pasa a borrador: $tag"
  [[ "${SIMULAR:-0}" == 1 ]] || gh api -X PATCH "repos/$REPO/releases/$id" -F draft=true --silent
done
