//go:build android

// Android relay experiment (new file). Apache-2.0.
package allregions

func init() {
 // Do not fall back to upstream's direct encrypted DNS endpoint: the bridge
 // uses the current Android network and honors system/VPN private DNS policy.
 fallbackLookupSRV=netLookupSRV
}
