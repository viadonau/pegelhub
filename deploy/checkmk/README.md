# Checkmk Local Check for QA Conditions

[`pegelhub_qa`](pegelhub_qa) reports each enabled QA profile as one Checkmk
service. It reads Core's status contract from inside the Core container, so it
needs no credentials and the management port stays unpublished.

## Install

On the PegelHub host:

```bash
sudo install -m 0755 deploy/checkmk/pegelhub_qa /usr/lib/check_mk_agent/local/pegelhub_qa
```

The agent must be able to run `docker`. If more than one PegelHub stack runs on
the host, set `PEGELHUB_COMPOSE_PROJECT` at the top of the installed copy. Run a
service discovery for the host afterwards.

## Services

| Service | State |
| --- | --- |
| `PegelHub QA` | OK with the number of monitored profiles, or CRIT if Core or its status endpoint cannot be reached |
| `PegelHub QA <profile ID>` | The profile's [condition](../../core/docs/quality.md#conditions), with its name and a short summary in the details |

Services are named after the profile ID, so renaming a profile keeps its service.
The service of a disabled profile vanishes until the next discovery.

## Other Monitoring Tools

The same conditions are available as JSON inside the deployment network:

```bash
docker exec <core-container> curl -fsS localhost:8081/actuator/pegelhub
```

The [QA guide](../../core/docs/quality.md#status-contract) describes the contract.
