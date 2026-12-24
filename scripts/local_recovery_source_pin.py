"""Independently reviewed optional ordinary native recovery relay pins."""
from pathlib import Path
import json

EXPECTED = {'client': 'android-attendee',
 'foundation_gateway_sha256': '0bdb6ebefd9234f4d12f14d904d494cb76aa45fc8f5d9116a37005aafdeb7860',
 'foundation_gateway_source': 'scripts/native_bench/local_attendee_recovery_gateway.py',
 'foundation_host_commit': 'e74d57941ab118f4a608d5bd2ed091ebfa7d02fc',
 'persistent_recovery_code': False,
 'prefix': '/connection/v1/android-attendee/local-recovery/',
 'production_authorized': False,
 'profile': 'synthetic-test',
 'reg_commit': '9faeff7fd8e13e17b60ad57b1bbc36d3635d2f5e',
 'reg_recovery_contract_sha256': 'b0c8e2685ca7263fb6ead6425b63d7decb73bf3c179ea60d0fb9754f1e0d9dbb',
 'reg_sha256': '6f5046944b8f0b03282319618c74092c641c57fd52c471688fd85f05eb46d862',
 'reg_version': '0.1.0-dev.33',
 'schema_version': 1}

STAFF_EXPECTED = {'client': 'android-staff',
 'foundation_gateway_sha256': '1c982799272167b86bf2044d1efb9c0646c888b83a091423a878e0d37478b5a7',
 'foundation_gateway_source': 'scripts/native_bench/local_staff_recovery_gateway.py',
 'foundation_host_commit': 'e74d57941ab118f4a608d5bd2ed091ebfa7d02fc',
 'mfa_reset': False,
 'persistent_recovery_code': False,
 'prefix': '/connection/v1/android-staff/local-recovery/',
 'production_authorized': False,
 'profile': 'synthetic-test',
 'schema_version': 1,
 'staff_commit': '5b6a30d5662fcb7780d3bc99b01dc9a5f6e81ed5',
 'staff_recovery_contract_sha256': '973af2af24e53a80f518fb2d9186def4fde897fe1670a1acc8f2c9cd8bc472f0',
 'staff_sha256': '6d81f43d742adba5e2be0f1b81be92aefc3da5a3e93061abc143dfb9dbd8f098',
 'staff_version': '0.1.0-dev.38'}

def verify_local_recovery_pin(root):
    for name,expected in (("local-attendee-recovery-pin.json",EXPECTED),("local-staff-recovery-pin.json",STAFF_EXPECTED)):
        if json.loads((Path(root)/"config"/name).read_text())!=expected:
            raise ValueError("Exact reviewed native recovery gateway required")
