# Router setup — deeper notes

Appendix to [ROUTER_SETUP.md](ROUTER_SETUP.md). Read that first; this file is for people whose
router has opinions.

---

## The OpenWrt rule that actually forces DNS

Setting "Use custom DNS servers" on the WAN interface is necessary but not sufficient: a client can
still use its own DNS. To close that, redirect all outbound DNS to the router and drop what escapes:

```
# /etc/config/firewall — Force all DNS through the router
config redirect
    option target 'DNAT'
    option name 'force-dns-53'
    option src 'lan'
    option proto 'tcp udp'
    option src_dport '53'
    option dest_ip '192.168.1.1'
    option dest_port '53'

# Drop DoT (port 853) to anywhere except your chosen resolver, so clients cannot bypass
config rule
    option name 'block-dot-except-family'
    option src 'lan'
    option dest 'wan'
    option proto 'tcp'
    option dest_port '853'
    option target 'REJECT'
```

Then set the resolver on the router itself:

```
# /etc/config/dhcp → 'dnsmasq' section
option server '1.1.1.3'
option server '1.0.0.3'
# or DoT via stubby/unbound if you run one
```

Restart: `/etc/init.d/firewall restart && /etc/init.d/dnsmasq restart`.

---

## Mikrotik (RouterOS 7)

```
/ip dns set servers=1.1.1.3,1.0.0.3 allow-remote-requests=yes
/ip firewall nat add chain=dstnat protocol=udp dst-port=53 in-interface=bridge action=redirect to-ports=53
/ip firewall nat add chain=dstnat protocol=tcp dst-port=53 in-interface=bridge action=redirect to-ports=53
```

Optional, to stop DoT:

```
/ip firewall filter add chain=forward protocol=tcp dst-port=853 action=drop
```

---

## Asus (stock firmware)

1. WAN → Internet Connection → **DNS Server**: `1.1.1.3`, `1.0.0.3`.
2. **DNS Director** (newer firmware): set "Global Redirection" to *Router* so clients cannot use
   their own DNS.
3. Older firmware: Firewall → General → *Enable DNS-based filter*.

## Fritz!Box

Internet → Zugangsdaten → DNS-Server → *Andere DNS-Server verwenden*: `1.1.1.3`, `1.0.0.3`.
Then Heimnetz → Netzwerk → Netzwerkeinstellungen → *DNS-Server über DHCP bekannt geben* off, and
*DNS-Rebind-Schutz* on.

## TP-Link Deco (mesh)

App → Advanced → DHCP Server → DNS Server: set both to the family addresses. Deco does not offer
forced DNS; note the limitation.

---

## Testing a resolver by hand (no router change)

Before committing, check the resolver is reachable and filtering from your network:

```bash
# Cloudflare for Families
dig @1.1.1.3 example.com +short

# A known adult domain should return 0.0.0.0 or NXDOMAIN, not an IP
dig @1.1.1.3 pornhub.com +short

# CleanBrowsing Family
dig @185.228.168.168 example.com +short
```

If the second command returns a normal IP, the resolver is not filtering from your network — some
ISPs hijack port 53. In that case, use DNS-over-TLS (the app's Private DNS) and skip the router
change.

---

## Router configurations that cannot be fixed

Some ISP-supplied routers:

- hide the DNS fields entirely,
- force the ISP's DNS and drop port 53 to other servers,
- or reset custom DNS on every firmware update.

In those cases, the honest advice is: put your own router behind the ISP modem (bridge mode) or
rely on the phone app. Do not claim to a family member that the TV is covered if it isn't.
