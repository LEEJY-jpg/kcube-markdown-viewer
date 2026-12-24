#!/usr/bin/env bash
# Maven 을 받아 풀고 PATH 에 넣는다. 이미 풀려 있으면(캐시) 받지 않는다.
# Maven Central 이 가끔 429(요청 과다)를 돌려주므로 다시 시도하고, 그래도 안 되면 Apache 보관소에서 받는다.
# 사용법: setup-maven.sh <버전> <sha512> <설치 폴더>
set -euo pipefail

version=$1
sha512=$2
dir=$3
file="apache-maven-$version-bin.tar.gz"

# 테스트에서 주소를 바꿀 수 있다
urls=${MAVEN_URLS:-"https://repo.maven.apache.org/maven2/org/apache/maven/apache-maven/$version/$file
https://archive.apache.org/dist/maven/maven-3/$version/binaries/$file"}

if [ ! -x "$dir/bin/mvn" ]; then
	tmp=$(mktemp -d)
	trap 'rm -rf "$tmp"' EXIT
	ok=
	for url in $urls; do
		echo "Downloading $url"
		if curl -fsSL --retry 4 --retry-all-errors --retry-max-time 90 --connect-timeout 15 --max-time 120 -o "$tmp/$file" "$url" \
				&& echo "$sha512  $tmp/$file" | shasum -a 512 -c -; then
			ok=1
			break
		fi
		echo "::warning title=Maven download failed::$url"
	done
	[ -n "$ok" ] || { echo "::error title=Maven download failed::$file"; exit 1; }
	mkdir -p "$dir"
	tar -xzf "$tmp/$file" -C "$dir" --strip-components=1
fi

echo "$dir/bin" >> "$GITHUB_PATH"
"$dir/bin/mvn" -v
