package com.skyagent.mapper;

import com.skyagent.domain.entity.Dish;
import org.apache.ibatis.annotations.Param;

import java.math.BigDecimal;
import java.util.List;

/**
 * 菜品与分类查询 Mapper。
 */
public interface DishMapper {

    List<Dish> findByNameLike(@Param("keyword") String keyword);

    List<Dish> searchDishes(
            @Param("categoryName") String categoryName,
            @Param("maxPrice") BigDecimal maxPrice,
            @Param("spicyLevel") String spicyLevel,
            @Param("onlyAvailable") boolean onlyAvailable
    );

    List<String> listCategoryNames();
}
