#!/usr/bin/env bash
# Merges a release of the original Aegis app into a local branch and checks the result.
# Runs only on your own machine: it pushes nothing and starts no CI.
#
# Usage: tools/upstream-sync.sh [tag]
#   Without a tag it uses the newest Aegis release tag (vX.Y or vX.Y.Z).
#   The merge happens on a new branch upstream-sync/<tag>, made from the branch you are on.
#   Afterwards it builds the debug APK and runs lint and the unit tests.

set -euo pipefail

UPSTREAM_URL="https://github.com/beemdevelopment/aegis.git"
cd "$(git rev-parse --show-toplevel)"

if [ -n "$(git status --porcelain)" ]; then
    echo "Your working tree has uncommitted changes. Commit or stash them first." >&2
    exit 1
fi

# Find the remote that points at Aegis, or add one named "upstream".
remote="$(git remote -v | awk -v u="$UPSTREAM_URL" '$2 == u && $3 == "(fetch)" { print $1; exit }')"
if [ -z "$remote" ]; then
    remote="upstream"
    git remote add "$remote" "$UPSTREAM_URL"
fi

echo "Fetching tags from $remote ..."
git fetch --quiet --tags "$remote"

tag="${1:-}"
if [ -z "$tag" ]; then
    tag="$(git ls-remote --tags --refs "$remote" 'v*' | awk -F/ '{ print $3 }' \
        | grep -E '^v[0-9]+\.[0-9]+(\.[0-9]+)?$' | sort -V | tail -n 1)"
fi
if ! git rev-parse -q --verify "refs/tags/$tag" > /dev/null; then
    echo "Tag $tag not found." >&2
    exit 1
fi

if git merge-base --is-ancestor "$tag" HEAD; then
    echo "Aegis $tag is already merged into $(git rev-parse --abbrev-ref HEAD)."
    exit 0
fi

base="$(git rev-parse --abbrev-ref HEAD)"
branch="upstream-sync/$tag"
git switch -c "$branch"

echo "Merging Aegis $tag into $branch (from $base) ..."
if ! git merge --no-ff --no-edit -m "Merge Aegis $tag" "$tag"; then
    echo
    echo "The merge has conflicts. Resolve them, run 'git merge --continue', then run the checks:"
    echo "  ./gradlew assembleGithubDebug lintGithubDebug testGithubDebugUnitTest"
    git diff --name-only --diff-filter=U
    exit 2
fi

gradle="./gradlew"
case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) gradle="./gradlew.bat" ;; esac

echo "Building and testing ..."
"$gradle" -q assembleGithubDebug lintGithubDebug testGithubDebugUnitTest

echo
echo "Done. Aegis $tag is merged on $branch and the build, lint and unit tests pass."
echo "Nothing was pushed. Check the app, then merge $branch into $base."
