package com.mmbox.xbrowser.view

import android.content.Context
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.cardview.widget.CardView
import androidx.core.content.withStyledAttributes
import com.mmbox.xbrowser.R

class PokerCardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : CardView(context, attrs, defStyleAttr) {

    private val contentView: View
    private val ivPokerLogo: ImageView
    private val tvPokerTitle: TextView
    private val btnPoker: Button

    init {
        LayoutInflater.from(context).inflate(R.layout.item_poker_card, this, true)
        contentView = findViewById(R.id.pokerCardContent)
        ivPokerLogo = findViewById(R.id.ivPokerLogo)
        tvPokerTitle = findViewById(R.id.tvPokerTitle)
        btnPoker = findViewById(R.id.poker)

        context.withStyledAttributes(attrs, R.styleable.PokerCardView) {
            getDrawable(R.styleable.PokerCardView_pokerCardBackground)?.let {
                setCardContentBackground(it)
            }
            getDrawable(R.styleable.PokerCardView_pokerLogo)?.let {
                setPokerLogo(it)
            }
            getString(R.styleable.PokerCardView_pokerTitle)?.let {
                setPokerTitle(it)
            }
        }
    }

    fun setCardContentBackground(drawable: Drawable?) {
        contentView.background = drawable
    }

    fun setCardContentBackground(@DrawableRes resId: Int) {
        contentView.setBackgroundResource(resId)
    }

    fun setPokerLogo(drawable: Drawable?) {
        ivPokerLogo.setImageDrawable(drawable)
    }

    fun setPokerLogo(@DrawableRes resId: Int) {
        ivPokerLogo.setImageResource(resId)
    }

    fun setPokerTitle(title: CharSequence?) {
        tvPokerTitle.text = title
    }

    fun setOnPokerClickListener(listener: OnClickListener?) {
        btnPoker.setOnClickListener(listener)
    }
}
