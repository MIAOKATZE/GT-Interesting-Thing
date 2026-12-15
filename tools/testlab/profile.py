"""GTIT native configuration and Pocket client profile."""
import hashlib
import json
import os
from pathlib import Path
import uuid


CONFIG = ('config/gtit/testlab.cfg', 'testlab', 'enabled', 1048580)
CLIENT_UPDATES = {'clientUiEnabled': ('B', 'true')}
CLIENT_RUNNER = None
CLIENT_WORKSPACE = 'miaotest-client-qa'
CLIENT_METADATA = ('client-launch.json', 'host-helper-compile.json')
CLIENT_TOPOLOGY = 'run-owned-integrated'


def client_mode(args, config, preparing, blockers):
    if not config['clientUiEnabled'] and not preparing:
        blockers.append('GTIT clientUiEnabled disabled; use --prepare for temporary native UI opt-in')
    if args.case not in ('all', 'client-ui-pocket'):
        blockers.append('Native client adapter profile is client-ui-pocket; other cases use their declared lane')
    return 'client-ui-pocket'


def prepare_ioport(world: Path):
    """Install the single-use legacy cell only after the host creates its fresh world."""
    marker = world / '.miaotest-host-owner.json'
    if world.resolve() != world or marker.is_symlink() or set(world.iterdir()) != {marker}:
        raise ValueError('IOPort needs a fresh run-owned server world')
    owner = json.loads(marker.read_text(encoding='utf-8'))
    run_id = str(uuid.UUID(owner['runId']))
    if owner['runId'] != run_id or owner.get('parent') != str(world.parent) or world.name != 'MiaoHost-' + run_id:
        raise ValueError('IOPort world ownership mismatch')
    if any(os.environ.get(key) for key in ('GTIT_TESTLAB_INFINITY_RESTORED_BACKUP',
                                           'GTIT_TESTLAB_INFINITY_BACKUP_DIRECTORY')):
        raise ValueError('IOPort legacy input cannot be combined with a backup override')
    fixture = Path(__file__).parent / 'fixtures' / 'GTIT_InfinityCellStorage.dat.gz'
    payload = fixture.read_bytes()
    digest = hashlib.sha256(payload).hexdigest()
    if digest != '374fa6d0509bd16630afb30567d3d9b2b94b8ac80d6c3932e22545830ab25fcd':
        raise ValueError('IOPort legacy fixture changed')
    data = world / 'data'
    data.mkdir()
    with (data / fixture.stem).open('xb') as output:
        output.write(payload)
    return digest
