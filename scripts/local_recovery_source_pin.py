"""Independently reviewed optional native attendee recovery relay pin."""
from pathlib import Path
import json

EXPECTED = {'client': 'android-attendee',
 'foundation_gateway_sha256': '9b32c74e591aaf5048f1759c602eb5934fff52a5d9d31fdcc777bf5784d75189',
 'foundation_gateway_source': 'scripts/native_bench/local_attendee_recovery_gateway.py',
 'foundation_host_commit': 'd02dea8f0fdc2519d6cc774644a3c362fbf0b7c3',
 'persistent_recovery_code': False,
 'prefix': '/connection/v1/android-attendee/local-recovery/',
 'production_authorized': False,
 'profile': 'synthetic-test',
 'reg_commit': 'b078abf78dc8c1fffc7cf9f4f9a43bc60fded93f',
 'reg_recovery_contract_sha256': 'b0c8e2685ca7263fb6ead6425b63d7decb73bf3c179ea60d0fb9754f1e0d9dbb',
 'reg_sha256': '6f451cda7ddc2c3dfdecc7940c1bb9b2b944cf0185ff15d214656fef744c9ab0',
 'reg_version': '0.1.0-dev.32',
 'schema_version': 1}

def verify_local_recovery_pin(root):
    if json.loads((Path(root)/"config/local-attendee-recovery-pin.json").read_text())!=EXPECTED:
        raise ValueError("Exact reviewed native attendee recovery gateway required")
