<script setup lang="ts">
import { t } from '@nextcloud/l10n'
import NcAppContent from '@nextcloud/vue/components/NcAppContent'
import NcContent from '@nextcloud/vue/components/NcContent'
import NcEmptyContent from '@nextcloud/vue/components/NcEmptyContent'
</script>

<template>
	<NcContent appName="minnodo">
		<NcAppContent>
			<NcEmptyContent
				name="Minnodo"
				:description="t('minnodo', 'Your tasks will appear here.')" />
		</NcAppContent>
	</NcContent>
</template>
