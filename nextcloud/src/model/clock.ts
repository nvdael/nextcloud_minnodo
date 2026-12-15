/**
 * The clock that stamps this tab's mutations: the browser's time, corrected to the server's, and
 * never going backwards. See docs/sync.md#clocks.
 */
export class Clock {
	private offset = 0
	private last = 0
	private readonly now: () => number

	/**
	 * @param now the browser's time in milliseconds; a parameter for the tests
	 */
	constructor(now: () => number = Date.now) {
		this.now = now
	}

	/**
	 * Learns the difference with the server's time from a response.
	 *
	 * @param serverTime the response's serverTime
	 * @param sentAt when the request was sent, in the browser's time
	 * @param receivedAt when the response arrived, in the browser's time
	 */
	adjust(serverTime: string, sentAt: number, receivedAt: number): void {
		const server = Date.parse(serverTime)
		if (!Number.isNaN(server)) {
			this.offset = server - (sentAt + receivedAt) / 2
		}
	}

	/**
	 * The clock for a new mutation, in milliseconds since 1970.
	 */
	next(): number {
		this.last = Math.max(Math.round(this.now() + this.offset), this.last + 1)
		return this.last
	}
}
