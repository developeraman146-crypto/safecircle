# Router setup guide

The phone app protects the phone. This guide protects **the house** — the TV, the laptop, the
tablet, the console, the old phone in a drawer, and the guest who asks for the Wi-Fi password.

It takes about ten minutes, once. It is the highest-leverage thing a circle can do after setting
the PIN.

---

## What you are doing

You are pointing the router's DNS at a **family filter**. Every device that uses your Wi-Fi then
gets adult, gambling, phishing and malware domains filtered before the connection is even opened.
No app to install, no device to configure, nothing to bypass by switching browsers.

Two free, account-free options:

| Resolver | What it blocks | IPv4 addresses | DNS-over-TLS name |
|---|---|---|---|
| **Cloudflare for Families** | Adult content, malware, phishing | `1.1.1.3` and `1.0.0.3` | `family.cloudflare-dns.com` |
| **CleanBrowsing Family** | Adult content, mixed content, proxies | listed on CleanBrowsing's free page | `family-filter-dns.cleanbrowsing.org` |

Use Cloudflare if you want the simplest, fastest option. Use CleanBrowsing if you want stricter
proxy blocking and are in a region where it is fast enough. **Do both?** Not possible on one
router — pick one. The app can use either on the phone; the router can use either; they do not
have to match.

---

## Before you start

- You need access to the router's admin page. If you rent the router from your ISP and it is
  locked, ask them whether custom DNS is allowed — increasingly, this is the real answer: many ISPs
  block it.
- Write down the current DNS values before changing anything, so undo is trivial.

---

## Steps

### 1. Find the router

The admin address is usually printed on a sticker underneath:

- `192.168.0.1`
- `192.168.1.1`
- `192.168.1.254` (some ISPs)
- `router.asus.com`, `tplinkwifi.net`, `fritz.box` (brand shortcuts)

Open it in a browser **on a device already joined to the Wi-Fi**.

### 2. Log in

The default username/password is also on the sticker. Common defaults: `admin` / `admin`,
`admin` / `password`, `admin` / (blank). If someone changed it and nobody remembers, reset the
router with a paperclip in the reset hole — then set it up again using this guide.

**While you are here: change the admin password.** A router with the sticker password is a bigger
hole than anything this app fixes.

### 3. Find the DNS fields

Menus differ by brand. Look under one of:

- **Internet** → WAN → *DNS servers*
- **Network** → WAN → *DNS*
- **Advanced** → **DHCP Server** → *DNS Server* (this one covers devices handed addresses by DHCP)
- **LAN** → *DNS*
- **WAN Settings** → *Use these DNS servers*

You are looking for two boxes labelled something like **Primary DNS** and **Secondary DNS**.

### 4. Enter the addresses

For Cloudflare for Families:

```
Primary   : 1.1.1.3
Secondary : 1.0.0.3
```

For CleanBrowsing Family, enter the two addresses shown on their free-resolver page.

### 5. Turn off "smart" DNS if the router has it

Some routers have:

- **"Automatic DNS"** → set to **Manual**
- **"DNS Proxy"** → leave on if it exists; it forwards to the servers you set
- **"Use ISP DNS"** → off

### 6. Force DNS, if the router supports it

This is the step that closes the biggest hole: a laptop or phone can be set to its own DNS and
ignore the router's. Look for:

- **Block external DNS** (Asus)
- **Force DNS / DNS Rebind Protection** (OpenWrt)
- **Firewall → Custom rules** (advanced)
- **"Prevent DNS bypass"** on some ISP-supplied routers

If your router has no such option, do not worry — set the router DNS anyway, and note that a
determined device can still bypass it. The phone app covers the phones.

### 7. Save and restart

Save, then reboot the router (some models need it; all models behave better after it).

### 8. Test it

On **three different devices** — phone, laptop, and the TV if it has a browser:

1. Open an adult site you know the name of. It should fail to load.
2. Open `https://one.one.one.one/help` (or CleanBrowsing's test page) — the DNS test page should
   confirm filtering.
3. Open YouTube. Restricted Mode should be on (look for the "Restricted Mode" label at the bottom
   of the page).

If a device still loads adult sites but the laptop does not, that device is using a hard-coded DNS
(common on smart TVs and some consoles) — see [What if a device ignores the router](#what-if-a-device-ignores-the-router).

---

## Brand cheat-sheet

| Router | Where |
|---|---|
| **TP-Link** | Advanced → Network → Internet → *Use These DNS Servers* |
| **Asus** | WAN → *Internet Connection* → DNS Server; then **"Forward local domain queries to upstream DNS"** and consider `DNS Director` to force all clients |
| **Netgear** | Internet Setup → *Use These DNS Servers* |
| **Linksys** | Connectivity → Local Network → *DNS 1 / DNS 2* |
| **D-Link** | Setup → Internet → *Manual* → DNS Addresses |
| **Mikrotik** | IP → DNS → Servers; add a NAT redirect rule for UDP/53 to force it |
| **OpenWrt** | Network → Interfaces → WAN → *Use custom DNS servers*; or Network → DHCP/DNS → *DNS forwardings*; then add firewall rule forcing UDP/53 |
| **ISP router (locked)** | Usually no access. Ask the ISP; if refused, put your own router in front of it, or use the phone app only |
| **Mobile hotspot** | Not configurable on stock Android. Covered by the phone app's Private DNS |

Fuller notes, including the exact OpenWrt firewall rule, are in
[`docs/ROUTER_SETUP_NOTES.md`](ROUTER_SETUP_NOTES.md).

---

## What if a device ignores the router

Some devices ship with hard-coded DNS (notably some smart TVs, consoles, and cheap streaming
sticks). Options, in order of effort:

1. **Turn on "force DNS"** on the router if it has it (step 6).
2. **Add the device to a guest network** that uses the same DNS, if your router allows per-network
   DNS.
3. **Set DNS on the device itself.** TVs and consoles usually allow a manual DNS in network
   settings — use the same two addresses.
4. **Accept it, and use the phone app.** The phone is where the problem usually lives.

---

## Undoing it

Set the DNS boxes back to **Automatic / Obtain via DHCP**, save, reboot. Nothing else in this guide
changes your router.

---

## Why this is optional (but recommended)

The app's own Private DNS is per-device and cannot be configured by a ruse like "let me use your
phone for a second" on another device. The router is the only single change that covers devices
you do not hold. For a circle that shares a home, it is the most valuable ten minutes in this
project.

For circles who do not share a home, skip it: the phone app stands alone, and nothing in the app
depends on the router.
