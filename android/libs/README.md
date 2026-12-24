# Library AndroidX

Diunduh hanya dari Google Maven resmi
(`https://dl.google.com/dl/android/maven2/`). SHA-1 tiap berkas
diverifikasi terhadap berkas `.sha1` resmi dan dicek ulang oleh
`build.sh` sebelum build.

| Berkas | SHA-1 resmi |
| --- | --- |
| `webkit-1.12.1.aar` | `952ea5c16ab05a40f3b95c68e38c56cdc1ef2e97` |
| `annotation-jvm-1.8.1.jar` | `b8a16fe526014b7941c1debaccaf9c5153692dbb` |
| `annotation-experimental-1.4.1.aar` | `7851235e2a16ce50270a74b555edaf9209b42864` |
| `core-1.1.0.aar` | `b9addd897d6b9c8634fe789bdb82f993171432ae` |

`androidx.webkit:webkit:1.12.1` menyediakan Multi-Profile
(`ProfileStore`, `WebViewCompat.setProfile`) untuk sesi WebView
terpisah per profil. Tiga berkas lain adalah dependency compile
resminya menurut POM Google Maven; `androidx.core` juga menyediakan
`FileProvider` untuk installer update.
