// Copies the Forgejo releases of this repository to its copy on GitHub: the same tag, name and
// notes, and the same files (see docs/releasing.md#the-copy-on-github). What GitHub has already is
// left alone, so the next run completes a run that failed. The files of the tag being built are
// taken from dist/, older ones are downloaded from Forgejo.
//
// Environment: API and TOKEN for this repository on Forgejo, MIRROR_API and MIRROR_TOKEN for its
// copy on GitHub. Runs in the root of the repository, with its tags.
import { execFileSync } from 'node:child_process'
import { existsSync, readFileSync } from 'node:fs'

const { API, TOKEN, MIRROR_API, MIRROR_TOKEN } = process.env

const forgejo = { Authorization: `token ${TOKEN}` }
const github = {
	Authorization: `Bearer ${MIRROR_TOKEN}`,
	Accept: 'application/vnd.github+json',
	'X-GitHub-Api-Version': '2022-11-28',
	'User-Agent': 'minnodo-release',
}

async function call(url, { method = 'GET', headers, body, expect = [200] }) {
	const response = await fetch(url, { method, headers, body })
	if (!expect.includes(response.status)) {
		throw new Error(`${method} ${url} gave HTTP ${response.status}: ${await response.text()}`)
	}
	return response
}

async function main() {
	if (!MIRROR_TOKEN) {
		throw new Error('The secret MIRROR_GITHUB_TOKEN is not set; see docs/releasing.md#the-copy-on-github')
	}

	// The published releases on Forgejo, oldest first.
	const releases = []
	for (let page = 1; ; page++) {
		const list = await (await call(`${API}/releases?limit=50&page=${page}`, { headers: forgejo })).json()
		if (list.length === 0) break
		releases.push(...list.filter((release) => !release.draft))
	}
	releases.sort((a, b) => Date.parse(a.created_at) - Date.parse(b.created_at))
	const newest = releases.filter((release) => !release.prerelease).at(-1)

	for (const release of releases) {
		const tag = release.tag_name
		const found = await call(`${MIRROR_API}/releases/tags/${encodeURIComponent(tag)}`, {
			headers: github,
			expect: [200, 404],
		})
		let copy
		if (found.status === 200) {
			copy = await found.json()
		} else {
			// The push mirror normally has the tag there already; if not, GitHub makes it on the same
			// commit, and the mirror leaves it as it is.
			const commit = execFileSync('git', ['rev-list', '-n', '1', tag], { encoding: 'utf8' }).trim()
			const created = await call(`${MIRROR_API}/releases`, {
				method: 'POST',
				headers: { ...github, 'Content-Type': 'application/json' },
				body: JSON.stringify({
					tag_name: tag,
					target_commitish: commit,
					name: release.name,
					body: release.body,
					prerelease: release.prerelease,
					make_latest: release === newest ? 'true' : 'false',
				}),
				expect: [201],
			})
			copy = await created.json()
			console.log(`Copied the release of ${tag}`)
		}

		const attached = new Set(copy.assets.map((asset) => asset.name))
		const upload = copy.upload_url.replace(/\{.*\}$/, '')
		for (const asset of release.assets) {
			if (attached.has(asset.name)) continue
			const local = `dist/${asset.name}`
			const data = existsSync(local)
				? readFileSync(local)
				: Buffer.from(await (await call(asset.browser_download_url, { headers: forgejo })).arrayBuffer())
			await call(`${upload}?name=${encodeURIComponent(asset.name)}`, {
				method: 'POST',
				headers: { ...github, 'Content-Type': 'application/octet-stream' },
				body: data,
				expect: [201],
			})
			console.log(`Attached ${asset.name} to the release of ${tag}`)
		}
	}
}

main().catch((error) => {
	console.log(`::error::${error.message}`)
	process.exit(1)
})
