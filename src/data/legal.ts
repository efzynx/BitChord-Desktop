import type { Locale } from './showcase'

export type LegalPageKind = 'privacy' | 'terms'

export interface LegalSectionItem {
  text: string
  codePrefix?: string
}

export interface LegalSection {
  id: string
  title: string
  paragraphs?: string[]
  bullets?: LegalSectionItem[]
  hasGooglePolicyLink?: boolean
  hasLicenseLink?: boolean
  hasContactLinks?: boolean
}

export interface LegalPageContent {
  docTitle: string
  title: string
  updated: string
  sections: LegalSection[]
}

export const LEGAL_NAV_COPY: Record<
  Locale,
  {
    home: string
    releases: string
    privacy: string
    terms: string
    download: string
    onThisPage: string
    backHome: string
    footerCopy: string
    footerSource: string
    footerGuide: string
  }
> = {
  en: {
    home: 'Home',
    releases: 'Releases',
    privacy: 'Privacy Policy',
    terms: 'Terms of Service',
    download: 'Download',
    onThisPage: 'Sections',
    backHome: 'Back to BitChord Showcase',
    footerCopy: 'BitChord Desktop · GPLv3 · Maintained by efzynx (upstream: Kushagra Singh)',
    footerSource: 'Source Code',
    footerGuide: 'User Guide',
  },
  id: {
    home: 'Beranda',
    releases: 'Rilis',
    privacy: 'Kebijakan Privasi',
    terms: 'Ketentuan Layanan',
    download: 'Unduh',
    onThisPage: 'Daftar Bagian',
    backHome: 'Kembali ke Showcase',
    footerCopy: 'BitChord Desktop · GPLv3 · Dikelola efzynx (kredit hulu: Kushagra Singh)',
    footerSource: 'Kode Sumber',
    footerGuide: 'Panduan Pengguna',
  },
}

export const LEGAL_CONTENT: Record<LegalPageKind, Record<Locale, LegalPageContent>> = {
  privacy: {
    en: {
      docTitle: 'Privacy Policy — BitChord Desktop',
      title: 'Privacy Policy',
      updated: 'Last updated: November 27, 2026',
      sections: [
        {
          id: 'overview',
          title: '1. Overview & Local-First Design',
          paragraphs: [
            'BitChord Desktop is a free, open-source desktop music player licensed under the GNU General Public License v3.0 (GPLv3). The application is designed to run locally on your computer without centralized tracking servers, behavioral telemetry, or advertising SDKs.',
            'Your playback preferences, local playlists, listening history, and Replay statistics are stored locally on your device using standard operating system storage.',
          ],
        },
        {
          id: 'google-drive',
          title: '2. Google Drive Backup & User Data',
          paragraphs: [
            'If you choose to connect Google Drive under Settings > Backup and Restore, BitChord Desktop uses OAuth 2.0 with PKCE to access only the following limited Google API scope:',
          ],
          bullets: [
            {
              codePrefix: 'https://www.googleapis.com/auth/drive.appdata',
              text: 'Provides access solely to a hidden application-specific folder in your Google Drive. BitChord Desktop cannot view, read, modify, or delete any of your personal Google Drive files or folders outside that hidden app folder.',
            },
            {
              text: 'Basic Google account metadata (email address and display name from Google Drive About) is displayed inside the app so you know which Google account is connected.',
            },
          ],
        },
        {
          id: 'limited-use',
          title: '3. Google API Services User Data Policy (Limited Use)',
          hasGooglePolicyLink: true,
          paragraphs: [
            'Backup files uploaded to your Google Drive app folder contain compressed JSON snapshots of your non-credential app settings, local playlists, liked/disliked track IDs, playback history, and monthly Replay listening statistics. Account cookies, passwords, and third-party API tokens are strictly excluded from backups.',
          ],
          bullets: [
            {
              text: 'Google user data accessed via Drive App Data is used exclusively to provide backup, restore, and Replay synchronization features directly requested by you inside BitChord Desktop.',
            },
            {
              text: 'BitChord Desktop does not transfer, sell, or share your Google user data with third parties, advertisers, or AI/ML training pipelines.',
            },
            {
              text: 'OAuth tokens remain encrypted or stored locally on your machine (using Windows DPAPI on Windows and local OS preferences on Linux/macOS) and are never sent to the maintainer’s servers.',
            },
          ],
        },
        {
          id: 'byo-control',
          title: '4. Custom OAuth (BYO) & Data Control',
          paragraphs: [
            'For maximum transparency, BitChord Desktop also supports Bring Your Own (BYO) Google Cloud Desktop OAuth Client IDs and direct access tokens, allowing you to use your own Google Cloud project instead of the built-in client.',
            'You can disconnect Google Drive at any time inside Settings > Backup and Restore > Google Drive backup (which revokes the token and clears local credentials), delete individual cloud backups in-app, or remove the hidden app data directly from Google Drive via Settings > Manage apps.',
          ],
        },
        {
          id: 'third-party',
          title: '5. Third-Party Services',
          paragraphs: [
            'When you use optional music and metadata features, BitChord Desktop communicates directly from your computer with the third-party services you choose to enable:',
          ],
          bullets: [
            { text: 'YouTube / YouTube Music for catalog search, stream resolution, and optional account library sync.' },
            { text: 'Lyrics providers (LRCLIB, Musixmatch, YouTube) and optional scrobbling/presence services (Last.fm, ListenBrainz, Discord local IPC, Spotify Canvas).' },
            { text: 'Listen Together party servers (default community relay or self-hosted/Cloudflare Quick Tunnel) only when you explicitly join or host a party session.' },
          ],
        },
        {
          id: 'contact',
          title: '6. Contact',
          hasContactLinks: true,
          paragraphs: [
            'If you have questions about this Privacy Policy or wish to report a privacy concern, please contact the maintainer via email or open an issue on GitHub.',
          ],
        },
      ],
    },
    id: {
      docTitle: 'Kebijakan Privasi — BitChord Desktop',
      title: 'Kebijakan Privasi',
      updated: 'Pembaruan terakhir: 27 November 2026',
      sections: [
        {
          id: 'overview',
          title: '1. Ringkasan & Arsitektur Lokal',
          paragraphs: [
            'BitChord Desktop adalah pemutar musik desktop open-source gratis berlisensi GNU General Public License v3.0 (GPLv3). Aplikasi berjalan lokal di komputer Anda tanpa server pelacakan terpusat, telemetri perilaku, maupun SDK iklan.',
            'Preferensi pemutaran, playlist lokal, riwayat dengar, dan statistik Replay disimpan secara lokal di perangkat Anda menggunakan penyimpanan standar sistem operasi.',
          ],
        },
        {
          id: 'google-drive',
          title: '2. Cadangan Google Drive & Data Pengguna',
          paragraphs: [
            'Jika Anda menghubungkan Google Drive di menu Settings > Backup and Restore, BitChord Desktop menggunakan OAuth 2.0 + PKCE untuk meminta izin terbatas berikut saja:',
          ],
          bullets: [
            {
              codePrefix: 'https://www.googleapis.com/auth/drive.appdata',
              text: 'Memberi akses hanya ke folder aplikasi tersembunyi di Google Drive Anda. BitChord Desktop tidak dapat melihat, membaca, mengubah, atau menghapus file dan folder Google Drive pribadi Anda di luar folder aplikasi tersembunyi tersebut.',
            },
            {
              text: 'Metadata dasar akun Google (alamat email dan nama tampilan dari Google Drive About) hanya ditampilkan di dalam aplikasi agar Anda mengetahui akun mana yang terhubung.',
            },
          ],
        },
        {
          id: 'limited-use',
          title: '3. Kebijakan Data Pengguna Layanan Google API (Limited Use)',
          hasGooglePolicyLink: true,
          paragraphs: [
            'File cadangan berisi snapshot JSON terkompresi dari pengaturan non-kredensial, playlist lokal, ID lagu disukai/tidak disukai, riwayat putar, dan statistik Replay bulanan. Cookie akun, kata sandi, dan token API pihak ketiga dikecualikan secara ketat.',
          ],
          bullets: [
            {
              text: 'Data pengguna Google melalui Drive App Data hanya digunakan untuk menyediakan fitur cadangan, pemulihan, dan sinkronisasi Replay yang Anda aktifkan di dalam BitChord Desktop.',
            },
            {
              text: 'BitChord Desktop tidak menjual, memindahkan, atau membagikan data pengguna Google Anda ke pihak ketiga, pengiklan, maupun pelatihan model AI/ML.',
            },
            {
              text: 'Token OAuth disimpan lokal atau terenkripsi di komputer Anda (menggunakan Windows DPAPI di Windows dan preferensi OS lokal di Linux/macOS) serta tidak pernah dikirim ke server pengembang.',
            },
          ],
        },
        {
          id: 'byo-control',
          title: '4. OAuth Kustom (BYO) & Kontrol Data',
          paragraphs: [
            'Untuk transparansi penuh, BitChord Desktop mendukung metode Bring Your Own (BYO) OAuth Client ID maupun token akses langsung sehingga Anda dapat memakai proyek Google Cloud Anda sendiri.',
            'Anda dapat memutus koneksi Google Drive kapan saja dari Settings > Backup and Restore > Google Drive backup (otomatis mencabut token dan menghapus kredensial lokal), menghapus file cadangan di aplikasi, atau menghapus data aplikasi langsung dari Google Drive > Setelan > Kelola aplikasi.',
          ],
        },
        {
          id: 'third-party',
          title: '5. Layanan Pihak Ketiga',
          paragraphs: [
            'Saat fitur musik dan metadata opsional digunakan, BitChord Desktop berkomunikasi langsung dari komputer Anda ke layanan pihak ketiga yang Anda aktifkan:',
          ],
          bullets: [
            { text: 'YouTube / YouTube Music untuk pencarian katalog, streaming audio, dan sinkronisasi pustaka opsional.' },
            { text: 'Penyedia lirik (LRCLIB, Musixmatch, YouTube) serta layanan scrobbling/presence opsional (Last.fm, ListenBrainz, Discord IPC lokal, Spotify Canvas).' },
            { text: 'Server Listen Together (server komunitas bawaan, server mandiri, atau Cloudflare Quick Tunnel) hanya ketika Anda bergabung atau membuat sesi.' },
          ],
        },
        {
          id: 'contact',
          title: '6. Kontak',
          hasContactLinks: true,
          paragraphs: [
            'Jika Anda memiliki pertanyaan tentang Kebijakan Privasi ini atau ingin melaporkan masalah privasi, silakan hubungi pengelola melalui email atau buka issue di GitHub.',
          ],
        },
      ],
    },
  },
  terms: {
    en: {
      docTitle: 'Terms of Service — BitChord Desktop',
      title: 'Terms of Service',
      updated: 'Last updated: November 27, 2026',
      sections: [
        {
          id: 'license',
          title: '1. Acceptance of Terms & Open-Source License',
          hasLicenseLink: true,
          paragraphs: [
            'By downloading or using BitChord Desktop, you agree to these Terms of Service. BitChord Desktop is an independent, community-maintained desktop port of BitChord (originally created by Kushagra Singh) and is distributed as free and open-source software under the GNU General Public License v3.0 (GPLv3).',
          ],
        },
        {
          id: 'usage',
          title: '2. Use of the Application',
          paragraphs: [
            'BitChord Desktop is a local client application for playing local audio files and streaming audio from supported external sources. You are solely responsible for how you configure third-party integrations, custom sources, and accounts within the application, as well as complying with the terms of service of any external service you choose to connect.',
          ],
        },
        {
          id: 'drive-backup',
          title: '3. Optional Google Drive Backup Feature',
          bullets: [
            {
              text: 'Google Drive backup and Replay synchronization are entirely optional features. You retain full ownership of all backup snapshots stored inside your Google Drive account.',
            },
            {
              text: 'You may use either the built-in OAuth sign-in or supply your own Google Cloud Desktop OAuth Client ID (BYO) or access token.',
            },
            {
              text: 'While care is taken to validate backups before applying them, you are encouraged to keep independent local copies of important playlists or data before restoring across devices.',
            },
          ],
        },
        {
          id: 'ip-affiliation',
          title: '4. Intellectual Property & Non-Affiliation',
          paragraphs: [
            'BitChord Desktop does not host or own third-party music recordings, album artwork, or lyrics retrieved from external APIs. All trademarks and media copyrights belong to their respective rights holders.',
            'BitChord Desktop is an unofficial, independent open-source client and is not affiliated with, endorsed by, or connected to Google LLC, YouTube, Apple Inc., Spotify AB, Last.fm, or Discord Inc.',
          ],
        },
        {
          id: 'warranty',
          title: '5. Disclaimer of Warranty & Limitation of Liability',
          paragraphs: [
            'Consistent with Sections 15 and 16 of the GNU General Public License v3.0, BitChord Desktop is provided on an "AS IS" and "AS AVAILABLE" basis, without warranties of any kind, express or implied, including merchantability, fitness for a particular purpose, or non-infringement.',
            'In no event shall the maintainer or contributors be liable for any direct, indirect, incidental, special, or consequential damages, or loss of data arising out of the use or inability to use the software or optional cloud backup features.',
          ],
        },
        {
          id: 'contact',
          title: '6. Changes & Contact',
          hasContactLinks: true,
          paragraphs: [
            'These terms may be updated as features evolve. Questions regarding BitChord Desktop can be directed to the maintainer by email or via GitHub Issues.',
          ],
        },
      ],
    },
    id: {
      docTitle: 'Ketentuan Layanan — BitChord Desktop',
      title: 'Ketentuan Layanan',
      updated: 'Pembaruan terakhir: 27 November 2026',
      sections: [
        {
          id: 'license',
          title: '1. Penerimaan Ketentuan & Lisensi Open-Source',
          hasLicenseLink: true,
          paragraphs: [
            'Dengan mengunduh atau menggunakan BitChord Desktop, Anda menyetujui Ketentuan Layanan ini. BitChord Desktop adalah port desktop independen berbasis komunitas dari BitChord (karya awal Kushagra Singh) yang didistribusikan secara gratis di bawah lisensi GNU General Public License v3.0 (GPLv3).',
          ],
        },
        {
          id: 'usage',
          title: '2. Penggunaan Aplikasi',
          paragraphs: [
            'BitChord Desktop adalah aplikasi klien lokal untuk memutar file audio lokal dan streaming dari sumber eksternal yang didukung. Anda bertanggung jawab penuh atas konfigurasi integrasi pihak ketiga, sumber kustom, dan akun yang Anda hubungkan serta kepatuhan terhadap ketentuan masing-masing layanan eksternal.',
          ],
        },
        {
          id: 'drive-backup',
          title: '3. Fitur Cadangan Google Drive (Opsional)',
          bullets: [
            {
              text: 'Pencadangan Google Drive dan sinkronisasi Replay bersifat sepenuhnya opsional. Anda tetap memegang kepemilikan penuh atas seluruh data cadangan di akun Google Drive Anda.',
            },
            {
              text: 'Anda bebas memilih masuk menggunakan OAuth bawaan atau memakai OAuth Client ID Google Cloud milik Anda sendiri (BYO) maupun token akses.',
            },
            {
              text: 'Meskipun file cadangan divalidasi sebelum dipulihkan, Anda tetap disarankan menyimpan ekspor lokal sebelum melakukan pemulihan lintas perangkat.',
            },
          ],
        },
        {
          id: 'ip-affiliation',
          title: '4. Hak Kekayaan Intelektual & Non-Afiliasi',
          paragraphs: [
            'BitChord Desktop tidak menyimpan atau memiliki rekaman musik, sampul album, atau lirik milik pihak ketiga yang diakses melalui API eksternal. Seluruh merek dagang dan hak cipta dimiliki oleh pemegang haknya masing-masing.',
            'BitChord Desktop adalah klien open-source independen tidak resmi serta tidak berafiliasi dengan, didukung oleh, maupun terhubung dengan Google LLC, YouTube, Apple Inc., Spotify AB, Last.fm, atau Discord Inc.',
          ],
        },
        {
          id: 'warranty',
          title: '5. Penafian Garansi & Batasan Tanggung Jawab',
          paragraphs: [
            'Sesuai Bagian 15 dan 16 lisensi GNU General Public License v3.0, BitChord Desktop disediakan "APA ADANYA" (AS IS) tanpa jaminan apa pun, baik tersurat maupun tersirat.',
            'Pengelola maupun kontributor tidak bertanggung jawab atas kerusakan langsung, tidak langsung, insidental, maupun kehilangan data yang timbul akibat penggunaan perangkat lunak ini atau fitur cadangan cloud opsional.',
          ],
        },
        {
          id: 'contact',
          title: '6. Perubahan & Kontak',
          hasContactLinks: true,
          paragraphs: [
            'Ketentuan ini dapat diperbarui seiring perkembangan fitur. Pertanyaan mengenai BitChord Desktop dapat disampaikan ke pengelola melalui email atau GitHub Issues.',
          ],
        },
      ],
    },
  },
}
