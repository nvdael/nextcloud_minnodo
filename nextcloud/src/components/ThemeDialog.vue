<script setup lang="ts">
import type { BackgroundName, ColorName } from '../model/themes.ts'

import { mdiCheck } from '@mdi/js'
import { t } from '@nextcloud/l10n'
import { computed } from 'vue'
import NcDialog from '@nextcloud/vue/components/NcDialog'
import NcIconSvgWrapper from '@nextcloud/vue/components/NcIconSvgWrapper'
import ThemeBackground from './ThemeBackground.vue'
import { BACKGROUND_NAMES, BACKGROUNDS, COLORS, themeOf } from '../model/themes.ts'
import { useSyncStore } from '../store/sync.ts'
import { backgroundName, colorName, swatch } from './themes.ts'

/**
 * Picks the theme of a list: a colour or a background (docs/spec.md#your-own-lists). A choice is
 * saved at once, so the list shows it behind the dialog; the dialog stays open to try another.
 */
const props = defineProps<{
	listId: string
}>()

const emit = defineEmits<{
	close: []
}>()

const store = useSyncStore()
const current = computed(() => themeOf(store.list(props.listId)?.theme ?? ''))

/**
 * Whether a colour is the list's theme.
 *
 * @param color the colour
 */
function isColor(color: ColorName): boolean {
	return current.value.kind === 'color' && current.value.color === color
}

/**
 * Whether a background is the list's theme.
 *
 * @param name the background
 */
function isBackground(name: BackgroundName): boolean {
	return current.value.kind === 'background' && current.value.name === name
}
</script>

<template>
	<NcDialog :name="t('minnodo', 'Change theme')" size="normal" @closing="emit('close')">
		<section class="theme-dialog__section" :aria-label="t('minnodo', 'Colors')">
			<h3 class="theme-dialog__heading">
				{{ t('minnodo', 'Colors') }}
			</h3>
			<div class="theme-dialog__colors">
				<button
					v-for="color in COLORS"
					:key="color"
					type="button"
					class="theme-dialog__color"
					:style="{ backgroundColor: swatch(color) }"
					:aria-label="colorName(color)"
					:aria-pressed="isColor(color) ? 'true' : 'false'"
					:title="colorName(color)"
					@click="store.setTheme(listId, `color:${color}`)">
					<NcIconSvgWrapper v-if="isColor(color)" :path="mdiCheck" />
				</button>
			</div>
		</section>
		<section class="theme-dialog__section" :aria-label="t('minnodo', 'Backgrounds')">
			<h3 class="theme-dialog__heading">
				{{ t('minnodo', 'Backgrounds') }}
			</h3>
			<div class="theme-dialog__backgrounds">
				<button
					v-for="name in BACKGROUND_NAMES"
					:key="name"
					type="button"
					class="theme-dialog__background"
					:class="{ 'theme-dialog__background--current': isBackground(name) }"
					:aria-label="backgroundName(name)"
					:aria-pressed="isBackground(name) ? 'true' : 'false'"
					:title="backgroundName(name)"
					@click="store.setTheme(listId, `background:${name}`)">
					<ThemeBackground :background="BACKGROUNDS[name]" />
					<span class="theme-dialog__label">{{ backgroundName(name) }}</span>
				</button>
			</div>
		</section>
	</NcDialog>
</template>

<style scoped>
.theme-dialog__section {
	margin-bottom: calc(var(--default-grid-baseline) * 4);
}

.theme-dialog__heading {
	margin: 0 0 calc(var(--default-grid-baseline) * 2);
	font-size: inherit;
	font-weight: bold;
}

.theme-dialog__colors {
	display: flex;
	flex-wrap: wrap;
	gap: calc(var(--default-grid-baseline) * 2);
}

.theme-dialog__color {
	display: flex;
	align-items: center;
	justify-content: center;
	width: var(--default-clickable-area);
	height: var(--default-clickable-area);
	min-height: 0;
	margin: 0;
	padding: 0;
	border: 2px solid transparent;
	border-radius: 50%;
	color: white;
	cursor: pointer;
}

.theme-dialog__color:focus-visible,
.theme-dialog__background:focus-visible {
	outline: 2px solid var(--color-main-text);
	outline-offset: 2px;
}

.theme-dialog__backgrounds {
	display: grid;
	grid-template-columns: repeat(auto-fill, minmax(120px, 1fr));
	gap: calc(var(--default-grid-baseline) * 2);
}

.theme-dialog__background {
	position: relative;
	display: flex;
	align-items: flex-end;
	height: 80px;
	margin: 0;
	padding: var(--default-grid-baseline) calc(var(--default-grid-baseline) * 2);
	overflow: hidden;
	border: 2px solid var(--color-border);
	border-radius: var(--border-radius-large);
	background-color: var(--color-main-background);
	cursor: pointer;
}

.theme-dialog__background--current {
	border-color: var(--color-primary-element);
}

.theme-dialog__label {
	position: relative;
	color: var(--color-main-text);
	font-weight: normal;
}
</style>
