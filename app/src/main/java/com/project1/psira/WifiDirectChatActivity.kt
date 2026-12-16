package com.project1.psira

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.NetworkInfo
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pDevice
import android.net.wifi.p2p.WifiP2pManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.IOException
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.io.PrintWriter
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket

class WifiDirectChatActivity : BaseActivity() {

    private lateinit var manager: WifiP2pManager
    private lateinit var channel: WifiP2pManager.Channel
    private var receiver: BroadcastReceiver? = null
    private var isReceiverRegistered = false
    private val intentFilter = IntentFilter()

    private lateinit var rvMessages: RecyclerView
    private lateinit var adapter: BluetoothChatAdapter
    private val messageList = mutableListOf<BluetoothMessage>()
    private lateinit var tvStatus: TextView
    private lateinit var etMessage: EditText
    private lateinit var btnSend: Button
    private lateinit var btnSendContainer: FrameLayout

    private var serverSocket: ServerSocket? = null
    private var serverThread: ServerThread? = null
    private var clientThread: ClientThread? = null
    private var dataTransferThread: DataTransferThread? = null

    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_wifi_direct_chat)

        manager = getSystemService(Context.WIFI_P2P_SERVICE) as WifiP2pManager
        channel = manager.initialize(this, mainLooper, null)

        rvMessages = findViewById(R.id.rvGhostMessages)
        tvStatus = findViewById(R.id.ghostStatusStrip)
        etMessage = findViewById(R.id.etGhostMessage)
        btnSend = findViewById(R.id.btnGhostSend)
        btnSendContainer = findViewById(R.id.btnGhostSendContainer)

        setSendEnabled(false)

        adapter = BluetoothChatAdapter(messageList)
        rvMessages.layoutManager = LinearLayoutManager(this)
        rvMessages.adapter = adapter

        loadLocalArchive()

        findViewById<Button>(R.id.btnDiscoverGhost).setOnClickListener {
            startDiscovery()
        }

        btnSendContainer.setOnClickListener {
            if (!btnSend.isEnabled) {
                showDisconnectedNotice()
            }
        }

        btnSend.setOnClickListener {
            if (!isDataTransferActive()) {
                setSendEnabled(false)
                showDisconnectedNotice()
                return@setOnClickListener
            }
            val text = etMessage.text.toString()
            if (text.isNotEmpty()) {
                sendMessage(text)
                etMessage.setText("")
                saveLocalArchive()
            }
        }

        setupIntentFilter()
        checkPermissions()
    }

    private fun isDataTransferActive(): Boolean {
        val thread = dataTransferThread
        return thread != null && thread.isAlive && !thread.socket.isClosed
    }

    private fun setSendEnabled(enabled: Boolean) {
        btnSend.isEnabled = enabled
        btnSend.alpha = if (enabled) 1.0f else 0.45f
    }

    private fun showDisconnectedNotice() {
        tvStatus.text = "SIGNAL: NOT CONNECTED"
        tvStatus.setTextColor(Color.RED)
        Toast.makeText(this, "Ghost Link not active. Discover and connect to a peer first.", Toast.LENGTH_SHORT).show()
    }

    private fun loadLocalArchive() {
        val prefs = getSharedPreferences("PsiRaGhostArchive", Context.MODE_PRIVATE)
        val raw = prefs.getString("history", "") ?: ""
        if (raw.isNotEmpty()) {
            val items = raw.split("[MSG_SEP]")
            for (item in items) {
                val fields = item.split("|")
                if (fields.size == 3) {
                    messageList.add(BluetoothMessage(fields[0], fields[1], fields[2] == "1"))
                }
            }
            if (messageList.isNotEmpty()) {
                adapter.notifyDataSetChanged()
                rvMessages.scrollToPosition(messageList.size - 1)
            }
        }
    }

    private fun saveLocalArchive() {
        val prefs = getSharedPreferences("PsiRaGhostArchive", Context.MODE_PRIVATE)
        val sb = StringBuilder()
        val start = if (messageList.size > 50) messageList.size - 50 else 0
        for (i in start until messageList.size) {
            val msg = messageList[i]
            sb.append("${msg.sender}|${msg.message}|${if (msg.isMe) "1" else "0"}")
            if (i < messageList.size - 1) sb.append("[MSG_SEP]")
        }
        prefs.edit().putString("history", sb.toString()).apply()
    }

    private fun setupIntentFilter() {
        intentFilter.addAction(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION)
        intentFilter.addAction(WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION)
        intentFilter.addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION)
        intentFilter.addAction(WifiP2pManager.WIFI_P2P_THIS_DEVICE_CHANGED_ACTION)
    }

    private fun hasRequiredWifiPermissions(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.NEARBY_WIFI_DEVICES
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun checkPermissions() {
        if (hasRequiredWifiPermissions()) return
        val permissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(Manifest.permission.NEARBY_WIFI_DEVICES)
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        ActivityCompat.requestPermissions(this, permissions, 102)
    }

    private fun isWifiEnabled(): Boolean {
        val wifiManager = applicationContext.getSystemService(Context.WIFI_SERVICE) as android.net.wifi.WifiManager
        return wifiManager.isWifiEnabled
    }

    @SuppressLint("MissingPermission")
    private fun startDiscovery() {
        if (!isWifiEnabled()) {
            Toast.makeText(this, "⚠ Wi-Fi must be ON for Ghost Network.", Toast.LENGTH_LONG).show()
            startActivity(Intent(android.provider.Settings.ACTION_WIFI_SETTINGS))
            return
        }

        val locationManager = getSystemService(Context.LOCATION_SERVICE) as android.location.LocationManager
        if (!locationManager.isProviderEnabled(android.location.LocationManager.GPS_PROVIDER)) {
            Toast.makeText(this, "⚠ Location/GPS must be ON for Node Discovery.", Toast.LENGTH_LONG).show()
            startActivity(Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS))
            return
        }

        if (!hasRequiredWifiPermissions()) {
            checkPermissions()
            return
        }

        manager.discoverPeers(channel, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                tvStatus.text = "SIGNAL: DISCOVERY INITIATED"
                tvStatus.setTextColor(Color.YELLOW)
            }

            override fun onFailure(reason: Int) {
                val errorMsg = when (reason) {
                    WifiP2pManager.P2P_UNSUPPORTED -> "P2P UNSUPPORTED ON THIS DEVICE"
                    WifiP2pManager.BUSY -> "SYSTEM BUSY (RETRYING...)"
                    WifiP2pManager.ERROR -> "INTERNAL RADIO ERROR"
                    else -> "UNKNOWN FAILURE ($reason)"
                }
                tvStatus.text = "SIGNAL: $errorMsg"
                tvStatus.setTextColor(Color.RED)
                if (reason == WifiP2pManager.BUSY) {
                    handler.postDelayed({ startDiscovery() }, 2000)
                }
            }
        })
    }

    private var ghostScanDialog: com.google.android.material.bottomsheet.BottomSheetDialog? = null

    private val peerListListener = WifiP2pManager.PeerListListener { peerList ->
        val peers = peerList.deviceList.toList()
        if (peers.isNotEmpty()) {
            if (ghostScanDialog?.isShowing == true) {
                ghostScanDialog?.dismiss()
            }
            val options = peers.map { "${it.deviceName}\n[${it.deviceAddress}]" }
            ghostScanDialog = PsiRaDialogs.showOptionsSheet(this, "GHOST SCAN RESULTS", options) { which ->
                connectToPeer(peers[which])
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun connectToPeer(device: WifiP2pDevice) {
        if (!hasRequiredWifiPermissions()) {
            checkPermissions()
            return
        }
        val config = WifiP2pConfig()
        config.deviceAddress = device.deviceAddress
        manager.connect(channel, config, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                tvStatus.text = "SIGNAL: HANDSHAKING..."
                tvStatus.setTextColor(Color.YELLOW)
            }

            override fun onFailure(reason: Int) {
                tvStatus.text = "SIGNAL: HANDSHAKE FAILED ($reason)"
                tvStatus.setTextColor(Color.RED)
            }
        })
    }

    private val connectionListener = WifiP2pManager.ConnectionInfoListener { info ->
        if (info.groupFormed && info.isGroupOwner) {
            tvStatus.text = "SIGNAL: NODE PRIMARY"
            tvStatus.setTextColor(Color.YELLOW)
            serverThread?.cancel()
            serverThread = ServerThread().also { it.start() }
        } else if (info.groupFormed) {
            val hostAddress = info.groupOwnerAddress?.hostAddress
            if (hostAddress.isNullOrEmpty()) {
                tvStatus.text = "SIGNAL: INVALID GROUP OWNER"
                tvStatus.setTextColor(Color.RED)
                return@ConnectionInfoListener
            }
            tvStatus.text = "SIGNAL: NODE SECONDARY"
            tvStatus.setTextColor(Color.YELLOW)
            clientThread?.cancel()
            clientThread = ClientThread(hostAddress).also { it.start() }
        }
    }

    private fun manageSocket(socket: Socket) {
        dataTransferThread?.cancel()
        val thread = DataTransferThread(socket)
        dataTransferThread = thread
        thread.start()
        handler.post {
            tvStatus.text = "SIGNAL: GHOST LINK ESTABLISHED"
            tvStatus.setTextColor(Color.GREEN)
            setSendEnabled(true)
        }
    }

    private fun resetConnectionState() {
        closeConnections()
        handler.post {
            setSendEnabled(false)
            tvStatus.text = "SIGNAL STATUS: DISCONNECTED"
            tvStatus.setTextColor(Color.parseColor("#666666"))
        }
    }

    private fun closeConnections() {
        dataTransferThread?.cancel()
        dataTransferThread = null
        clientThread?.cancel()
        clientThread = null
        serverThread?.cancel()
        serverThread = null
        try {
            serverSocket?.close()
        } catch (_: IOException) {
        }
        serverSocket = null
    }

    @Volatile
    private var pqcSessionKey: javax.crypto.SecretKey? = null

    private fun sendMessage(text: String) {
        val encrypted = try {
            AESEncryption.encryptWithKey(text, pqcSessionKey ?: AESEncryption.GLOBAL_GROUP_KEY)
        } catch (e: Exception) {
            PsiRaConverter.encode(text)
        }
        dataTransferThread?.write(encrypted)
        messageList.add(BluetoothMessage("You", text, true))
        adapter.notifyItemInserted(messageList.size - 1)
        rvMessages.scrollToPosition(messageList.size - 1)
    }

    private inner class ServerThread : Thread() {
        override fun run() {
            try {
                try {
                    serverSocket?.close()
                } catch (_: IOException) {
                }
                val ss = ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress(8888))
                }
                serverSocket = ss
                val socket = ss.accept()
                manageSocket(socket)
            } catch (e: Exception) {
                if (!isInterrupted) {
                    handler.post {
                        tvStatus.text = "SIGNAL: SERVER SOCKET ERROR"
                        tvStatus.setTextColor(Color.RED)
                    }
                }
            }
        }

        fun cancel() {
            interrupt()
            try {
                serverSocket?.close()
            } catch (_: IOException) {
            }
            serverSocket = null
        }
    }

    private inner class ClientThread(val host: String) : Thread() {
        @Volatile
        private var activeSocket: Socket? = null

        override fun run() {
            val maxAttempts = 5
            val retryDelayMs = 1200L
            var lastError: Exception? = null

            for (attempt in 1..maxAttempts) {
                if (isInterrupted) return
                var socket: Socket? = null
                try {
                    socket = Socket()
                    activeSocket = socket
                    socket.connect(InetSocketAddress(host, 8888), 5000)
                    manageSocket(socket)
                    return
                } catch (e: Exception) {
                    lastError = e
                    try {
                        socket?.close()
                    } catch (_: IOException) {
                    }
                    activeSocket = null
                    if (isInterrupted) return
                    if (attempt < maxAttempts) {
                        handler.post {
                            tvStatus.text = "SIGNAL: CONNECTING ($attempt/$maxAttempts)..."
                            tvStatus.setTextColor(Color.YELLOW)
                        }
                        try {
                            sleep(retryDelayMs)
                        } catch (_: InterruptedException) {
                            return
                        }
                    }
                }
            }

            if (!isInterrupted) {
                handler.post {
                    setSendEnabled(false)
                    tvStatus.text = "SIGNAL: CONNECTION FAILED (${lastError?.localizedMessage ?: "TIMEOUT"})"
                    tvStatus.setTextColor(Color.RED)
                    Toast.makeText(
                        this@WifiDirectChatActivity,
                        "Failed to establish Ghost Link after $maxAttempts attempts.",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }

        fun cancel() {
            interrupt()
            try {
                activeSocket?.close()
            } catch (_: IOException) {
            }
            activeSocket = null
        }
    }

    private inner class DataTransferThread(val socket: Socket) : Thread() {
        private val inputStream = socket.getInputStream()
        private val outputStream = socket.getOutputStream()

        override fun run() {
            val reader = BufferedReader(InputStreamReader(inputStream))
            val myEcKp = HybridPqcEngine.generateEcKeyPair()
            val myMlKem = HybridPqcEngine.generateMlKemKeyPair()
            val myEcPubB64 = android.util.Base64.encodeToString(myEcKp.public.encoded, android.util.Base64.NO_WRAP)
            val myPqcPubB64 = android.util.Base64.encodeToString(myMlKem.publicKeyBytes, android.util.Base64.NO_WRAP)
            var peerEcPubB64: String? = null

            // Initiate Hybrid PQC ephemeral handshake
            try {
                val hello = org.json.JSONObject().apply {
                    put("ecPubB64", myEcPubB64)
                    put("pqcPubB64", myPqcPubB64)
                }.toString()
                write("__PSIRA_PQC_HELLO__:$hello")
            } catch (_: Exception) {}

            try {
                while (!isInterrupted && !socket.isClosed) {
                    val received = reader.readLine() ?: break
                    if (received.startsWith("__PSIRA_PQC_HELLO__:")) {
                        try {
                            val json = org.json.JSONObject(received.removePrefix("__PSIRA_PQC_HELLO__:"))
                            val theirEcB64 = json.getString("ecPubB64")
                            val theirPqcB64 = json.getString("pqcPubB64")
                            peerEcPubB64 = theirEcB64
                            if (myEcPubB64 < theirEcB64) {
                                val theirEcPub = HybridPqcEngine.decodeEcPublicKey(
                                    android.util.Base64.decode(theirEcB64, android.util.Base64.NO_WRAP)
                                )
                                val ecdhSecret = HybridPqcEngine.computeEcdhRawSecret(myEcKp.private, theirEcPub)
                                val encap = HybridPqcEngine.encapsulate(
                                    android.util.Base64.decode(theirPqcB64, android.util.Base64.NO_WRAP)
                                )
                                pqcSessionKey = HybridPqcEngine.deriveHybridAesKey(ecdhSecret, encap.sharedSecretBytes)
                                val kemCtB64 = android.util.Base64.encodeToString(encap.ciphertextBytes, android.util.Base64.NO_WRAP)
                                write("__PSIRA_PQC_KEM__:$kemCtB64")
                                handler.post { tvStatus.text = "SIGNAL: HYBRID PQC LINKED" }
                            }
                        } catch (_: Exception) {}
                        continue
                    }
                    if (received.startsWith("__PSIRA_PQC_KEM__:")) {
                        try {
                            val theirEcB64 = peerEcPubB64 ?: continue
                            val kemCt = android.util.Base64.decode(
                                received.removePrefix("__PSIRA_PQC_KEM__:"),
                                android.util.Base64.NO_WRAP
                            )
                            val theirEcPub = HybridPqcEngine.decodeEcPublicKey(
                                android.util.Base64.decode(theirEcB64, android.util.Base64.NO_WRAP)
                            )
                            val ecdhSecret = HybridPqcEngine.computeEcdhRawSecret(myEcKp.private, theirEcPub)
                            val mlkemSecret = HybridPqcEngine.decapsulate(myMlKem.seedBytes, kemCt)
                            pqcSessionKey = HybridPqcEngine.deriveHybridAesKey(ecdhSecret, mlkemSecret)
                            handler.post { tvStatus.text = "SIGNAL: HYBRID PQC LINKED" }
                        } catch (_: Exception) {}
                        continue
                    }

                    val activeKey = pqcSessionKey
                    val decoded = (if (activeKey != null) {
                        try {
                            val d = AESEncryption.decryptWithKey(received, activeKey)
                            if (d != received && d.isNotEmpty()) d else null
                        } catch (_: Exception) { null }
                    } else null) ?: try {
                        AESEncryption.decryptWithKey(received, AESEncryption.GLOBAL_GROUP_KEY)
                    } catch (e: Exception) {
                        PsiRaConverter.decodeAny(received)
                    }
                    handler.post {
                        messageList.add(BluetoothMessage("Agent", decoded, false))
                        adapter.notifyItemInserted(messageList.size - 1)
                        rvMessages.scrollToPosition(messageList.size - 1)
                        saveLocalArchive()
                    }
                }
            } catch (_: Exception) {
            } finally {
                pqcSessionKey = null
                try {
                    socket.close()
                } catch (_: IOException) {
                }
                if (!isInterrupted) {
                    handler.post {
                        if (dataTransferThread === this@DataTransferThread) {
                            dataTransferThread = null
                            setSendEnabled(false)
                            tvStatus.text = "SIGNAL: LINK TERMINATED"
                            tvStatus.setTextColor(Color.RED)
                        }
                    }
                }
            }
        }

        fun write(data: String) {
            Thread {
                try {
                    synchronized(outputStream) {
                        val writer = PrintWriter(BufferedWriter(OutputStreamWriter(outputStream)), true)
                        writer.println(data)
                    }
                } catch (e: Exception) {
                    handler.post {
                        tvStatus.text = "SIGNAL: SEND FAILED"
                        tvStatus.setTextColor(Color.RED)
                    }
                }
            }.start()
        }

        fun cancel() {
            interrupt()
            try {
                socket.close()
            } catch (_: IOException) {
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (receiver == null) {
            receiver = object : BroadcastReceiver() {
                @SuppressLint("MissingPermission")
                override fun onReceive(context: Context, intent: Intent) {
                    when (intent.action) {
                        WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION -> {
                            val state = intent.getIntExtra(WifiP2pManager.EXTRA_WIFI_STATE, -1)
                            if (state == WifiP2pManager.WIFI_P2P_STATE_ENABLED) {
                                if (!isDataTransferActive()) {
                                    tvStatus.text = "SIGNAL: WIFI P2P READY"
                                    tvStatus.setTextColor(Color.parseColor("#00FF00"))
                                }
                            } else {
                                resetConnectionState()
                                handler.post {
                                    tvStatus.text = "SIGNAL: WIFI P2P DISABLED"
                                    tvStatus.setTextColor(Color.RED)
                                }
                            }
                        }

                        WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION -> {
                            if (hasRequiredWifiPermissions()) {
                                manager.requestPeers(channel, peerListListener)
                            }
                        }

                        WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION -> {
                            @Suppress("DEPRECATION")
                            val networkInfo = IntentCompat.getParcelableExtra(
                                intent,
                                WifiP2pManager.EXTRA_NETWORK_INFO,
                                NetworkInfo::class.java
                            )
                            if (networkInfo?.isConnected == true) {
                                if (hasRequiredWifiPermissions()) {
                                    manager.requestConnectionInfo(channel, connectionListener)
                                }
                            } else {
                                resetConnectionState()
                            }
                        }
                    }
                }
            }
        }
        if (!isReceiverRegistered) {
            ContextCompat.registerReceiver(
                this,
                receiver,
                intentFilter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            isReceiverRegistered = true
        }
    }

    override fun onPause() {
        super.onPause()
        if (isReceiverRegistered) {
            try {
                receiver?.let { unregisterReceiver(it) }
            } catch (_: IllegalArgumentException) {
            } finally {
                isReceiverRegistered = false
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacksAndMessages(null)
        if (ghostScanDialog?.isShowing == true) {
            ghostScanDialog?.dismiss()
        }
        closeConnections()
    }
}
