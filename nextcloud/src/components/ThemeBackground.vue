<script setup lang="ts">
import type { Background } from '../model/themes.ts'

import { onBeforeUnmount, onMounted, ref, useId } from 'vue'
import { tint } from './themes.ts'

/**
 * A background of a list, drawn in code as an SVG that fills its parent (docs/data-model.md#themes):
 * its layers in order, with points as fractions of the size and circles sized by the shorter side.
 */
defineProps<{
	background: Background
}>()

/** How much of each colour the layers show, against the page's background. */
const STRENGTH = 40

const root = ref<HTMLElement | null>(null)
const width = ref(0)
const height = ref(0)
/** Unique per instance, for the gradients' IDs. */
const id = useId()
let observer: ResizeObserver | null = null

onMounted(() => {
	observer = new ResizeObserver(([entry]) => {
		if (entry !== undefined) {
			width.value = entry.contentRect.width
			height.value = entry.contentRect.height
		}
	})
	if (root.value !== null) {
		observer.observe(root.value)
	}
})

onBeforeUnmount(() => observer?.disconnect())
</script>

<template>
	<div ref="root" class="theme-background" aria-hidden="true">
		<svg
			v-if="width > 0 && height > 0"
			:width="width"
			:height="height"
			:viewBox="`0 0 ${width} ${height}`">
			<template v-for="(layer, index) in background.layers" :key="index">
				<rect
					v-if="layer.type === 'fill'"
					:width="width"
					:height="height"
					:style="{ fill: tint(layer.color, STRENGTH) }" />
				<template v-else-if="layer.type === 'linear'">
					<defs>
						<linearGradient
							:id="`${id}-${index}`"
							gradientUnits="userSpaceOnUse"
							:x1="layer.from[0] * width"
							:y1="layer.from[1] * height"
							:x2="layer.to[0] * width"
							:y2="layer.to[1] * height">
							<stop
								v-for="stop in layer.stops"
								:key="stop.offset"
								:offset="stop.offset"
								:style="{ stopColor: tint(stop.color, STRENGTH) }" />
						</linearGradient>
					</defs>
					<rect :width="width" :height="height" :fill="`url(#${id}-${index})`" />
				</template>
				<circle
					v-else
					:cx="layer.center[0] * width"
					:cy="layer.center[1] * height"
					:r="layer.radius * Math.min(width, height)"
					:style="{ fill: tint(layer.color, STRENGTH), opacity: layer.opacity }" />
			</template>
		</svg>
	</div>
</template>

<style scoped>
.theme-background {
	position: absolute;
	inset: 0;
	overflow: hidden;
	pointer-events: none;
}

.theme-background svg {
	display: block;
}
</style>
