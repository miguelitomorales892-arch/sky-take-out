package com.sky.mapper;

import com.github.pagehelper.Page;
import com.sky.dto.DishPageQueryDTO;
import com.sky.entity.Dish;
import com.sky.vo.DishOverViewVO;
import com.sky.vo.DishVO;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface DishMapper {

    /**
     * 根据分类 ID 查询菜品数量。
     */
    @Select("select count(id) from dish where category_id = #{categoryId}")
    Integer countByCategoryId(Long categoryId);


    /**
     * 新增菜品
     */
    void insert(Dish dish);

    /**
     * 菜品分页查询
     * @param dishPageQueryDTO
     * @return
     */
    Page<DishVO> pageQuery(DishPageQueryDTO dishPageQueryDTO);

    /**
     * 根据 ID 查询菜品
     */
    @Select("select * from dish where id = #{id}")
    Dish getById(Long id);

    /**
     * 根据 ID 删除菜品
     */
    @Delete("delete from dish where id = #{id}")
    void deleteById(Long id);

    /**
     * 批量删除菜品
     * @param ids
     */
    void deleteByIds(List<Long> ids);

    /**
     * 修改菜品
     */
    int update(Dish dish);

    /**
     * 根据分类 ID 查询菜品列表
     */
    @Select("select * from dish where category_id = #{categoryId}")
    List<DishVO> listDishVOByCategoryId(Long categoryId);

    /**
     * 按分类和状态查询菜品。
     */
    List<Dish> list(Dish dish);

    /**
     * 套餐启售时锁定关联菜品，避免同时修改菜品状态。
     */
    @Select("""
            select a.* from dish a join setmeal_dish b on a.id = b.dish_id
            where b.setmeal_id = #{setmealId} for update
            """)
    List<Dish> getBySetmealId(Long setmealId);

    DishOverViewVO getOverview(@Param("enabled") int enabled, @Param("disabled") int disabled);
}
