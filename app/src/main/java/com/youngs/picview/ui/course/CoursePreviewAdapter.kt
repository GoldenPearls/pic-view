package com.youngs.picview.ui.course

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions
import com.youngs.picview.R
import com.youngs.picview.databinding.ItemCoursePreviewBinding
import com.youngs.picview.domain.course.CourseStop
import java.time.format.DateTimeFormatter

/**
 * 코스 탭 "추천 코스" 목록.
 *
 * 한 줄이 정거장 하나입니다. 줄의 첫 정보는 이름이 아니라 **도착 시각**입니다 —
 * 이 화면의 약속이 "어디"가 아니라 "몇 시에 가면 빛이 맞는가"이기 때문입니다.
 */
class CoursePreviewAdapter(
    private val onClick: (CourseStop) -> Unit
) : ListAdapter<CourseStop, CoursePreviewAdapter.StopViewHolder>(DIFF) {

    class StopViewHolder(val binding: ItemCoursePreviewBinding) :
        RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = StopViewHolder(
        ItemCoursePreviewBinding.inflate(LayoutInflater.from(parent.context), parent, false)
    )

    override fun onBindViewHolder(holder: StopViewHolder, position: Int) {
        val stop = getItem(position)
        val context = holder.itemView.context

        with(holder.binding) {
            tvStopArrive.text = stop.arriveAt.format(HOUR_MINUTE)
            tvStopArrive.setTextColor(ContextCompat.getColor(context, stop.phase.colorRes))
            tvStopTitle.text = stop.spot.title
            val light = listOfNotNull(
                stop.phaseLabel, stop.sky?.sky?.takeIf { it.falls }?.fallName
            ).joinToString(" · ")
            tvStopNote.text = if (stop.travelMinutes > 0) {
                context.getString(R.string.course_stop_travel, light, stop.travelMinutes)
            } else {
                light
            }

            Glide.with(ivStopImage)
                .load(stop.spot.imageUrl.takeIf { it.isNotBlank() })
                .placeholder(R.drawable.bg_image_placeholder)
                .error(R.drawable.bg_image_placeholder)
                .centerCrop()
                .transition(DrawableTransitionOptions.withCrossFade(200))
                .into(ivStopImage)

            rowStop.setOnClickListener { onClick(stop) }
        }
    }

    companion object {
        private val HOUR_MINUTE: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

        private val DIFF = object : DiffUtil.ItemCallback<CourseStop>() {
            override fun areItemsTheSame(oldItem: CourseStop, newItem: CourseStop) =
                oldItem.spot.contentId == newItem.spot.contentId &&
                    oldItem.arriveAt == newItem.arriveAt

            override fun areContentsTheSame(oldItem: CourseStop, newItem: CourseStop) =
                oldItem == newItem
        }
    }
}
