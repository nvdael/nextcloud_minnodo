<script setup lang="ts">
import { t } from '@nextcloud/l10n'
import { ref } from 'vue'
import NcButton from '@nextcloud/vue/components/NcButton'
import NcDialog from '@nextcloud/vue/components/NcDialog'
import NcTextField from '@nextcloud/vue/components/NcTextField'
import { LIST_NAME_LENGTH } from '../model/lists.ts'

/**
 * Renames a list. A dialog of its own rather than editing in the navigation, because the
 * navigation shows the name without the emoji it starts with.
 */
const props = defineProps<{
	/** The current name. */
	value: string
}>()

const emit = defineEmits<{
	rename: [name: string]
	close: []
}>()

const name = ref(props.value)

/**
 * Renames the list, unless the name is empty or unchanged.
 */
function submit(): void {
	const trimmed = name.value.trim()
	if (trimmed !== '' && trimmed !== props.value) {
		emit('rename', trimmed)
	}
	emit('close')
}
</script>

<template>
	<NcDialog
		:name="t('minnodo', 'Rename list')"
		isForm
		@submit="submit"
		@closing="emit('close')">
		<NcTextField
			v-model="name"
			:label="t('minnodo', 'Name')"
			:maxlength="LIST_NAME_LENGTH"
			required />
		<template #actions>
			<NcButton type="submit" variant="primary">
				{{ t('minnodo', 'Save') }}
			</NcButton>
		</template>
	</NcDialog>
</template>
