package com.abaga129.tekisuto.ui.whitelist

import android.os.Bundle
import android.view.Menu
import android.widget.SearchView
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.abaga129.tekisuto.R
import com.abaga129.tekisuto.data.repository.AppWhitelistRepository
import com.abaga129.tekisuto.databinding.ActivityAppWhitelistBinding
import com.abaga129.tekisuto.ui.BaseActivity
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Picks the apps in which the floating button appears when the whitelist is on. */
@AndroidEntryPoint
class AppWhitelistActivity : BaseActivity() {

    @Inject lateinit var whitelist: AppWhitelistRepository
    private lateinit var binding: ActivityAppWhitelistBinding
    private var adapter: AppWhitelistAdapter? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAppWhitelistBinding.inflate(layoutInflater)
        setContentView(binding.root)
        padForSystemBars(binding.rootLayout)
        setSupportActionBar(binding.toolbar)
        showUpButton(getString(R.string.app_whitelist_title))
        binding.appList.layoutManager = LinearLayoutManager(this)

        lifecycleScope.launch {
            binding.progressBar.isVisible = true
            val apps = whitelist.installedApps()
            adapter = AppWhitelistAdapter(apps, whitelist.selectedPackages().toMutableSet()) { app, selected ->
                whitelist.setSelected(app, selected)
            }
            binding.appList.adapter = adapter
            binding.progressBar.isVisible = false
            binding.emptyView.isVisible = apps.isEmpty()
            binding.emptyView.setText(R.string.no_apps_found)
        }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.app_whitelist_menu, menu)
        (menu.findItem(R.id.action_search).actionView as SearchView).setOnQueryTextListener(
            object : SearchView.OnQueryTextListener {
                override fun onQueryTextSubmit(query: String?) = false
                override fun onQueryTextChange(newText: String?): Boolean {
                    adapter?.filter(newText.orEmpty())
                    return true
                }
            },
        )
        return true
    }
}
