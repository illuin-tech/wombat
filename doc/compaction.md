# Metric compaction

Sourced metrics are written as raw samples every 5 minutes, then periodically folded ("compacted") into fixed windows.

The dashboard and the HTTP API only read compacted rows, so the compaction window is also how long you'll wait before seeing fresh activity.

## Configuration

| Property                        | Default       | Description                                                                                      |
|---------------------------------|---------------|--------------------------------------------------------------------------------------------------|
| `persistence.compaction.cron`   | `0 1 * * * ?` | When compaction runs. Only closed windows are folded, so running it more often than they close is wasted. |
| `persistence.compaction.window` | `1h`          | Width of the compacted windows. Must be a multiple of the 5-minute sampling step and divide an hour (`5m`, `10m`, `15m`, `20m`, `30m`, `1h`); the app refuses to start otherwise. |
| `persistence.compaction.delay`  | `1m`          | How long after its end a window is left alone, so the last raw samples land in it before it is folded. |

> 🚨 We highly recommend keeping the default settings in production.
> A shorter window is meant for development, where seeing activity within minutes matters more than storage and query costs.

For instance, [`application-dev.yaml.dist`](../src/main/resources/application-dev.yaml.dist) uses a 5-minute window so that changes show up within minutes while developing.

## Using a shorter window

Here is what to expect from a window shorter than an hour:
* **fresher activity**: it is visible about one window (plus the delay) after it happens, instead of up to an hour later, and the hour in progress is partially shown
* **same results over whole hours**: rows are weighted by the span they cover, so totals, token and request counts, average CPU and container shares don't depend on the window
* **sharper range boundaries**: with hourly windows, a range starting or ending mid-hour drops or includes a whole hour, a shorter window narrows that error to its own width (so figures for these ranges can differ slightly from a deployment using the default)
* **a dip at the end of the timeline**: the hourly and daily steps are unchanged, but the last hourly point covers an unfinished hour until it closes
* **more storage**: up to 12× more compacted rows with a 5-minute window, and as many more rows to scan over long ranges

You can safely change the window on an existing database, in either direction:
* rows of different widths are weighted correctly
* windows that are already fully compacted are left as they are
* partially compacted ones are folded again
