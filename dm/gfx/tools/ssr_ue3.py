# An Unreal Engine 3 global shader cache (BMSG) or package (ue3_body, ue3_shaders: Batman: Arkham Knight).
# A reader of shader_split.py: shader_readers.py has the contract and the order

MAGICS = ((0, b'BMSG'), (0, bytes.fromhex('c1832a9e')))
JOB = None


def takes(ss, path, rel, head, args):
    return head[:4] == b'BMSG' or ss.ue3_package(head)   # a package: the tag and a positive file version (UE3)


def scan(ss, path, rel, head, args, found, trees):
    # PEANUTS: a profile whose engine keeps every shader in packages named so (ue3_shader_packages: Mortal Kombat 11's *_shaders.xxx) leaves the other packages unread. Its 4,100
    # other packages hold none, and one (Tweakvars.xxx) has a block neither Oodle decoder takes, which stopped the phone's split
    if ss.UE3_SHADER_PACKAGES and ss.ue3_package(head) and not rel.lower().endswith(ss.UE3_SHADER_PACKAGES): return rel, {}, set(), trees
    with ss.open(path, 'rb') as f: d = f.read()
    found += ss.ue3_shaders(ss.ue3_body(d, '/' + rel) if d[:4] == ss.UE3_TAG else d, '/' + rel)
    return rel, ss.uniq_keys(found), ss.var_pairs(found), trees
