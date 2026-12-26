package com.youngs.picview.ui.home

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions
import com.youngs.picview.R
import com.youngs.picview.databinding.ItemHomeSpotBinding
import com.youngs.picview.domain.light.SunTimes
import com.youngs.picview.domain.spot.SpotFactsTable
import com.youngs.picview.ui.model.SpotItem

/** 홈의 '다음 후보' 가로 목록. 사진, 이름, 그 장소의 빛이 맞는 시각만 말합니다. */
class HomeSpotAdapter(
    private val sunTimes: () -> SunTimes,
    private val onClick: (SpotItem) -> Unit
) : ListAdapter<SpotItem, HomeSpotAdapter.SpotViewHolder>(DIFF) {

    class SpotViewHolder(val binding: ItemHomeSpotBinding) :
        RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = SpotViewHolder(
        ItemHomeSpotBinding.inflate(LayoutInflater.from(parent.context), parent, false)
    )

    override fun onBindViewHolder(holder: SpotViewHolder, position: Int) {
        val item = getItem(position)
        val facts = SpotFactsTable.of(item.title, item.contentTypeId)

        with(holder.binding) {
            tvHomeSpotTitle.text = item.title
            tvHomeSpotTime.text = bestTimeText(root.context, sunTimes(), facts.bestPhase)

            Glide.with(ivHomeSpot)
                .load(item.imageUrl.takeIf { it.isNotBlank() })
                .placeholder(R.drawable.bg_image_placeholder)
                .error(R.drawable.bg_image_placeholder)
                .centerCrop()
                .transition(DrawableTransitionOptions.withCrossFade(200))
                .into(ivHomeSpot)

            root.setOnClickListener { onClick(item) }
        }
    }

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<SpotItem>() {
            override fun areItemsTheSame(oldItem: SpotItem, newItem: SpotItem) =
                oldItem.contentId == newItem.contentId

            override fun areContentsTheSame(oldItem: SpotItem, newItem: SpotItem) =
                oldItem == newItem
        }
    }
}
