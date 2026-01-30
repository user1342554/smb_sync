# SMB Sync - Android Backup App

An Android app that syncs folders from your phone to SMB network shares (NAS devices). Supports FRITZ!NAS, Ubuntu/Samba, and other SMB-compatible servers.

## Features

- **Manual sync**: No automatic scheduling - you control when syncs run
- **Multiple tasks**: Configure different source/destination pairs with separate credentials
- **Three sync modes**:
  - **One-way Strict**: Copy new files only, never overwrite existing files
  - **Mirror Additive**: Copy new files + update changed files (phone wins)
  - **Bidirectional**: Sync in both directions, newer/larger file wins
- **No deletes**: Files are never deleted in any mode
- **SMB protocol flexibility**: Auto-detect, or force SMB1 (legacy) or SMB2/3 (modern)
- **Secure credentials**: Passwords stored in Android Keystore-encrypted storage
- **Background sync**: Uses foreground service with progress notification
- **SAF integration**: Works with any folder accessible via Storage Access Framework

## Requirements

- Android 11 (API 30) or higher
- Network access to your NAS/SMB server
- SMB sharing enabled on your server

## Setup

### 1. Build the App

```bash
cd SmbSync
./gradlew assembleDebug
```

The APK will be at `app/build/outputs/apk/debug/app-debug.apk`

### 2. Install on Device

```bash
adb install app/build/outputs/apk/debug/app-debug.apk
```

### 3. Configure Your NAS

#### FRITZ!NAS

1. Access FRITZ!Box admin at http://fritz.box
2. Go to **Home Network → Storage (NAS)**
3. Enable **Storage (NAS) active**
4. Note the share name (usually `FRITZ.NAS`)
5. Create a user with NAS access under **System → FRITZ!Box Users**
6. Protocol preference: Try **Auto** first, fall back to **SMB1** if issues

#### Ubuntu/Samba

1. Install Samba: `sudo apt install samba`
2. Configure share in `/etc/samba/smb.conf`:
   ```ini
   [backup]
       path = /home/user/backup
       browseable = yes
       read only = no
       valid users = username
   ```
3. Set password: `sudo smbpasswd -a username`
4. Restart: `sudo systemctl restart smbd`
5. Protocol preference: Use **Auto** or **SMB2/3**

### 4. Create a Sync Task

1. Open SMB Sync app
2. Tap **+** to add a new task
3. Fill in:
   - **Task Name**: e.g., "Phone Photos"
   - **Source Folder**: Tap to select folder (e.g., DCIM/Camera)
   - **Host**: IP address or hostname (e.g., `192.168.178.1` or `fritz.nas`)
   - **Share**: Share name (e.g., `backup` or `FRITZ.NAS`)
   - **Path**: Subfolder in share (optional, e.g., `phone/photos`)
   - **Sync Mode**: Choose based on your needs
   - **Protocol**: Start with Auto
   - **Credential**: Tap **+** to create, then select

4. Tap **Create Task**

### 5. Run Sync

1. From task list, tap **Run** on a task
2. Or tap **Run All Tasks** to sync everything
3. Progress and logs are shown in real-time
4. Sync continues in background (notification shown)

## Sync Modes Explained

### One-way Strict
- Only copies files that don't exist on the server
- Never overwrites existing files
- Safe choice for backup archives where you don't want changes

### Mirror Additive
- Copies new files from phone to server
- Updates server files if phone version is newer
- Remote-only files are left untouched
- Good for keeping a backup that mirrors your phone

### Bidirectional
- Copies new files in both directions
- Conflicting files: newer wins, tie-breaker is larger size
- No files are ever deleted
- Good for keeping two locations in sync

## Conflict Resolution

When the same file exists on both phone and server:

1. **Compare modification time**: Newer file wins
2. **If times are similar (within 1 second)**: Larger file wins
3. **If both time and size match**: Skip (files are identical)

## Architecture

```
com.smb.sync/
├── data/
│   ├── db/           # Room database (tasks)
│   ├── credentials/  # Encrypted credential storage
│   ├── local/        # SAF wrapper for local files
│   └── remote/       # SMB implementations
├── sync/             # Sync engine (planner, executor)
├── runtime/          # Foreground service
├── ui/               # Jetpack Compose screens
└── di/               # Hilt dependency injection
```

### SMB Libraries

- **smbj** (SMB2/3): Modern protocol, better performance, for newer servers
- **jcifs-ng** (SMB1/2): Legacy support, better compatibility with older devices

## Known Limitations

- **No automatic scheduling**: Syncs must be started manually
- **No file deletion**: Files are never removed (additive only)
- **SAF timestamp issues**: Some Android devices/storage types report `lastModified = 0`
- **Large files**: Progress reporting may be inaccurate for files >2GB on SMB1
- **No guest access**: Credentials are always required
- **Concurrent syncs**: Only one sync can run at a time

## Troubleshooting

### Connection Failed

1. **Check network**: Ensure phone and NAS are on same network
2. **Check hostname**: Try IP address instead of hostname
3. **Check credentials**: Username/password correct? Domain needed?
4. **Check firewall**: Ensure SMB ports (445, 139) are open
5. **Try different protocol**: Switch between Auto/SMB1/SMB2_3

### FRITZ!NAS Specific Issues

- Use IP address `192.168.178.1` instead of `fritz.nas`
- Try SMB1 protocol if Auto fails
- Ensure user has NAS access rights in FRITZ!Box admin

### Files Not Syncing

- Check sync mode matches your expectations
- Verify source folder has files (check in file manager)
- Check logs in Run screen for specific errors

### Permission Denied

- Re-select source folder to refresh permissions
- Check SMB user has write access to share

## License

MIT License - See LICENSE file for details.

## Contributing

1. Fork the repository
2. Create feature branch
3. Write tests for new functionality
4. Submit pull request

## Version History

- **1.0**: Initial release
  - Task management (CRUD)
  - Three sync modes
  - SMB1 and SMB2/3 support
  - Foreground service with progress
  - Secure credential storage
