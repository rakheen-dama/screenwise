# seed-v2

A second synthetic data root for `e2e/tests/api/import.spec.ts` (T-031). The prof-test stack seeds
from `data/examples` at start-up; this root adds one ACTIVE synthetic term, `LEX-zz-0100`, which the
spec imports with the command-line importer and then expects the running service to block. Mounted
read-only at `/seed-v2` by `docker-compose.test.yml`. Synthetic tokens only.
