<script setup lang="ts">
import type { ImportSource } from '../api/imports.ts'

import { mdiImport } from '@mdi/js'
import { t } from '@nextcloud/l10n'
import NcButton from '@nextcloud/vue/components/NcButton'
import NcIconSvgWrapper from '@nextcloud/vue/components/NcIconSvgWrapper'

/**
 * The task apps to import from, in the settings (docs/spec.md#importing).
 */
defineProps<{
	sources: ImportSource[]
}>()

defineEmits<{
	import: [source: ImportSource]
}>()
</script>

<template>
	<div class="import-settings">
		<p>{{ t('minnodo', 'Bring your lists and tasks from another app to Minnodo. Nothing changes in the other app.') }}</p>
		<NcButton v-for="source in sources" :key="source.id" @click="$emit('import', source)">
			<template #icon>
				<NcIconSvgWrapper :path="mdiImport" />
			</template>
			{{ t('minnodo', 'Import from {name}', { name: source.name }) }}
		</NcButton>
	</div>
</template>

<style scoped>
.import-settings {
	display: flex;
	flex-direction: column;
	align-items: flex-start;
	gap: calc(var(--default-grid-baseline) * 2);
}
</style>
