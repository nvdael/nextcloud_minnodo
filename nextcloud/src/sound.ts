/**
 * The completion sound (the setting Play completion sound): two short rising tones made with the
 * Web Audio API, so there is no sound file to ship or license.
 */

let context: AudioContext | null = null

/**
 * Plays the completion sound, where the browser can.
 */
export function playCompletionSound(): void {
	if (typeof AudioContext === 'undefined') {
		return
	}
	context ??= new AudioContext()
	void context.resume()
	const start = context.currentTime
	for (const [offset, frequency] of [[0, 880], [0.09, 1318.5]] as const) {
		const tone = context.createOscillator()
		const volume = context.createGain()
		tone.frequency.value = frequency
		volume.gain.setValueAtTime(0.0001, start + offset)
		volume.gain.exponentialRampToValueAtTime(0.2, start + offset + 0.01)
		volume.gain.exponentialRampToValueAtTime(0.0001, start + offset + 0.35)
		tone.connect(volume).connect(context.destination)
		tone.start(start + offset)
		tone.stop(start + offset + 0.4)
	}
}
