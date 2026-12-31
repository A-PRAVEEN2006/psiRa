package com.project1.psira

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.util.Base64
import android.view.WindowManager
import android.widget.EditText
import android.widget.Toast
import java.io.ByteArrayOutputStream
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.*
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts

class GroupsActivity : BaseActivity() {

    private lateinit var groupAdapter: GroupAdapter
    private lateinit var groupList: ArrayList<Group>
    private lateinit var db: FirebaseDatabase

    private val imagePickerLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val uri = result.data?.data
            if (uri != null && selectedGroupIdForImage != null) {
                try {
                    val inputStream = contentResolver.openInputStream(uri)
                    val bitmap = BitmapFactory.decodeStream(inputStream)
                    
                    val outputStream = ByteArrayOutputStream()
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 40, outputStream)
                    val byteArray = outputStream.toByteArray()
                    val base64Image = Base64.encodeToString(byteArray, Base64.DEFAULT)
                    
                    db.getReference("groups").child(selectedGroupIdForImage!!).child("imageBase64").setValue(base64Image)
                    Toast.makeText(this, "Group Icon Updated!", Toast.LENGTH_SHORT).show()
                } catch (e: Exception) {
                    Toast.makeText(this, "Failed to encode image.", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ScreenSecurityHelper.apply(this)
        setContentView(R.layout.activity_groups)

        db = FirebaseDatabase.getInstance()
        val user = FirebaseAuth.getInstance().currentUser

        val rvGroups: RecyclerView = findViewById(R.id.rvGroups)
        rvGroups.layoutManager = LinearLayoutManager(this)
        groupList = ArrayList()
        groupAdapter = GroupAdapter(groupList) { clickedGroup ->
            handleGroupLongClick(clickedGroup)
        }
        rvGroups.adapter = groupAdapter

        // Load Groups the user has joined
        if (user != null) {
            val userGroupsRef = db.getReference("user_groups").child(user.uid)
            userGroupsRef.addValueEventListener(object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    groupList.clear()
                    for (groupSnapshot in snapshot.children) {
                        val groupId = groupSnapshot.key
                        if (groupId != null) {
                            db.getReference("groups").child(groupId).get().addOnSuccessListener { details ->
                                val group = details.getValue(Group::class.java)
                                if (group != null) {
                                    groupList.add(group)
                                    groupAdapter.notifyDataSetChanged()
                                }
                            }
                        }
                    }
                }
                override fun onCancelled(error: DatabaseError) {}
            })
        }

        // Floating Action Button to Create Groups
        val fabAddGroup: FloatingActionButton = findViewById(R.id.fabAddGroup)
        fabAddGroup.setOnClickListener {
            showCreateGroupDialog()
        }

        // Bottom Nav Listeners
        val bottomNav: BottomNavigationView = findViewById(R.id.bottomNavGroups)
        bottomNav.selectedItemId = R.id.nav_groups
        findViewById<android.view.View>(R.id.fabCenterDashboard)?.setOnClickListener {
            startActivity(Intent(this, NexusDashboardActivity::class.java))
            finish()
        }
        bottomNav.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_home -> {
                    startActivity(Intent(this, NexusDashboardActivity::class.java))
                    finish()
                    false
                }
                R.id.nav_chats -> {
                    startActivity(Intent(this@GroupsActivity, ChatsActivity::class.java))
                    finish()
                    true
                }
                R.id.nav_groups -> {
                    true
                }
                R.id.nav_death_note -> {
                    VaultAuthHelper.authenticateAndLaunch(this@GroupsActivity, bottomNav, R.id.nav_groups)
                    false
                }
                R.id.nav_settings -> {
                    startActivity(Intent(this, SettingsActivity::class.java))
                    finish()
                    false
                }
                else -> false
            }
        }
    }

    private fun showCreateGroupDialog() {
        val input = EditText(this)
        input.hint = "Enclave Name"
        input.setTextColor(android.graphics.Color.WHITE)
        input.setHintTextColor(android.graphics.Color.GRAY)

        PsiRaDialogs.showDeleteSheet(
            this,
            "INITIALIZE ENCLAVE",
            "Establish a new encrypted node for multi-agent communication.",
            "INITIALIZE",
            input
        ) {
            val name = input.text.toString().trim()
            if (name.isNotEmpty()) {
                createGroup(name)
            }
        }
    }

    private fun createGroup(name: String) {
        val groupId = (10000..99999).random().toString()
        val user = FirebaseAuth.getInstance().currentUser ?: return
        
        val newGroup = Group(
            id = groupId,
            name = name,
            createdBy = user.uid,
            adminUids = mapOf(user.uid to true),
            imageBase64 = null,
            memberCount = 1
        )
        
        db.getReference("groups").child(groupId).setValue(newGroup).addOnSuccessListener {
            db.getReference("groups").child(groupId).child("members").child(user.uid).setValue(true)
            db.getReference("user_groups").child(user.uid).child(groupId).setValue(true)
            GroupKeyManager.getOrFetchGroupKey(this, groupId) {}
            Toast.makeText(this, "Enclave Created: #$groupId", Toast.LENGTH_LONG).show()
        }
    }

    private var selectedGroupIdForImage: String? = null

    private fun handleGroupLongClick(group: Group) {
        val user = FirebaseAuth.getInstance().currentUser
        if (user != null && group.adminUids.containsKey(user.uid)) {
            val options = listOf("Add Member", "Change Group Icon", "Destroy Enclave")
            PsiRaDialogs.showOptionsSheet(this, "ADMIN CONTROL: ${group.name}", options) { which ->
                when (which) {
                    0 -> showAddMemberDialog(group)
                    1 -> pickGroupImage(group.id!!)
                    2 -> confirmDestroyGroup(group)
                }
            }
        } else {
            Toast.makeText(this, "Admin privileges required.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showAddMemberDialog(group: Group) {
        if (group.memberCount >= 50) {
            Toast.makeText(this, "Group is full (50/50)", Toast.LENGTH_SHORT).show()
            return
        }
        val input = EditText(this)
        input.hint = "Agent ID (5-7 Digits)"
        input.setTextColor(android.graphics.Color.WHITE)
        input.setHintTextColor(android.graphics.Color.GRAY)
        input.inputType = android.text.InputType.TYPE_CLASS_NUMBER

        PsiRaDialogs.showDeleteSheet(
            this,
            "RECRUIT AGENT",
            "Grant an agent access to vault '${group.name}'. Requires their unique Agent ID.",
            "RECRUIT",
            input
        ) {
            val agentId = input.text.toString().trim().removePrefix("#")
            if (agentId.length in 5..7) {
                addMemberByAgentId(group, agentId)
            } else {
                Toast.makeText(this, "Enter a valid 5 or 7-digit User ID", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun addMemberByAgentId(group: Group, agentId: String) {
        val cleanId = agentId.trim().removePrefix("#")
        val usersRef = FirebaseDatabase.getInstance().getReference("users")
        
        fun attachUserToGroup(uid: String) {
            db.getReference("user_groups").child(uid).child(group.id!!).setValue(true)
            db.getReference("groups").child(group.id!!).child("memberCount").setValue(group.memberCount + 1)
            GroupKeyManager.wrapGroupKeyForMember(this@GroupsActivity, group.id!!, uid)
            Toast.makeText(this@GroupsActivity, "Agent #$cleanId added securely.", Toast.LENGTH_SHORT).show()
        }

        usersRef.orderByChild("agentId").equalTo(cleanId).addListenerForSingleValueEvent(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                if (snapshot.exists()) {
                    val uid = snapshot.children.first().key
                    if (uid != null) {
                        attachUserToGroup(uid)
                    }
                } else {
                    val numericId = cleanId.toLongOrNull()
                    if (numericId != null) {
                        usersRef.orderByChild("agentId").equalTo(numericId.toDouble()).addListenerForSingleValueEvent(object : ValueEventListener {
                            override fun onDataChange(numSnap: DataSnapshot) {
                                if (numSnap.exists()) {
                                    val uid = numSnap.children.first().key
                                    if (uid != null) attachUserToGroup(uid)
                                } else {
                                    scanAllForGroup(group, cleanId)
                                }
                            }
                            override fun onCancelled(error: DatabaseError) {
                                scanAllForGroup(group, cleanId)
                            }
                        })
                    } else {
                        scanAllForGroup(group, cleanId)
                    }
                }
            }
            override fun onCancelled(error: DatabaseError) {
                scanAllForGroup(group, cleanId)
            }
        })
    }

    private fun scanAllForGroup(group: Group, targetId: String) {
        FirebaseDatabase.getInstance().getReference("users").addListenerForSingleValueEvent(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                for (child in snapshot.children) {
                    val raw = child.child("agentId").value?.toString()?.trim()?.removePrefix("#")
                    if (raw == targetId) {
                        val uid = child.key
                        if (uid != null) {
                            db.getReference("user_groups").child(uid).child(group.id!!).setValue(true)
                            db.getReference("groups").child(group.id!!).child("memberCount").setValue(group.memberCount + 1)
                            Toast.makeText(this@GroupsActivity, "Agent #$targetId added securely.", Toast.LENGTH_SHORT).show()
                            return
                        }
                    }
                }
                Toast.makeText(this@GroupsActivity, "Agent ID #$targetId not found in database.", Toast.LENGTH_SHORT).show()
            }
            override fun onCancelled(error: DatabaseError) {
                Toast.makeText(this@GroupsActivity, "Search Error: ${error.message}", Toast.LENGTH_SHORT).show()
            }
        })
    }

    private fun confirmDestroyGroup(group: Group) {
        PsiRaDialogs.showDeleteSheet(
            this,
            "WIPE ENCLAVE?",
            "This will permanently shred the group and all its encrypted messages.",
            "SHRED"
        ) {
            db.getReference("groups").child(group.id!!).removeValue()
            db.getReference("group_${group.id}").removeValue() // Delete chat history
            Toast.makeText(this, "Enclave completely eradicated.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun pickGroupImage(groupId: String) {
        selectedGroupIdForImage = groupId
        val intent = Intent(Intent.ACTION_PICK)
        intent.type = "image/*"
        imagePickerLauncher.launch(intent)
    }


}
