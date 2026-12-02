import asyncio
import unittest
from datetime import date, datetime, timedelta
from unittest.mock import AsyncMock, Mock, patch

from app.services.analytics import (
    analyze_top_rolls,
    calculate_kpi,
    generate_sales_trend,
    process_sales_data,
)


class AnalyticsServiceTests(unittest.TestCase):
    def setUp(self) -> None:
        today = datetime.now().date()
        self.records = [
            {
                "rollName": "Филадельфия",
                "saleDate": today.isoformat(),
                "quantity": 2,
                "pricePerUnit": 100,
                "totalAmount": 200,
                "unitCost": 60,
            },
            {
                "rollName": "Старый ролл",
                "saleDate": (today - timedelta(days=40)).isoformat(),
                "quantity": 10,
                "pricePerUnit": 50,
                "totalAmount": 500,
                "unitCost": 25,
            },
        ]

    def test_profit_uses_real_unit_cost(self) -> None:
        frame = process_sales_data(self.records)

        current = frame.loc[frame["rollName"] == "Филадельфия"].iloc[0]
        self.assertEqual(current["cost"], 120.0)
        self.assertEqual(current["profit"], 80.0)
        self.assertEqual(current["margin"], 40.0)

    def test_kpi_is_deterministic_and_filters_selected_period(self) -> None:
        frame = process_sales_data(self.records)

        first = calculate_kpi(frame, "week")
        second = calculate_kpi(frame, "week")

        self.assertEqual(first, second)
        self.assertEqual(first["total_profit"], 80.0)
        self.assertEqual(first["total_sales"], 2)
        self.assertIsNone(first["model_accuracy"])

    def test_top_rolls_and_trend_use_selected_period(self) -> None:
        frame = process_sales_data(self.records)

        top = analyze_top_rolls(frame, "week")
        trend = generate_sales_trend(frame, "week")

        self.assertEqual([item["name"] for item in top], ["Филадельфия"])
        self.assertEqual(len(trend), 1)
        self.assertEqual(trend[0]["revenue"], 200.0)
        self.assertIsNone(trend[0]["predicted"])


    def test_dashboard_uses_end_of_requested_historical_day(self) -> None:
        from app.routers.analytics import _load_dashboard

        records = [
            {"rollName": "previous", "saleDate": "2025-01-03T23:59:59", "quantity": 1, "totalAmount": 40, "unitCost": 10},
            {"rollName": "current", "saleDate": "2025-01-10T23:59:59", "quantity": 2, "totalAmount": 100, "unitCost": 20},
            {"rollName": "future", "saleDate": "2025-01-11T00:00:00", "quantity": 10, "totalAmount": 500, "unitCost": 20},
        ]
        client = Mock(get=AsyncMock(return_value=records))
        with patch("app.routers.analytics.service.get_confidence_score", return_value=None):
            dashboard = asyncio.run(_load_dashboard("week", client, end_date=date(2025, 1, 10)))

        self.assertEqual(dashboard["kpi"]["total_sales"], 2)
        self.assertEqual(dashboard["kpi"]["sales_change"], 100)
        self.assertEqual(dashboard["sales_trend"][0]["date"], "2025-01-10")
        self.assertEqual(dashboard["top_rolls"][0]["name"], "current")
        self.assertIn("2 порций", dashboard["insights"][0]["description"])

    def test_top_rolls_sorts_all_items_by_requested_metric_before_limit(self) -> None:
        records = [
            {"rollName": f"popular-{i}", "saleDate": "2025-01-10", "quantity": 20, "totalAmount": 100, "unitCost": 4}
            for i in range(12)
        ]
        records.extend([
            {"rollName": "profit leader", "saleDate": "2025-01-10", "quantity": 2, "totalAmount": 300, "unitCost": 40},
            {"rollName": "margin leader", "saleDate": "2025-01-10", "quantity": 1, "totalAmount": 50, "unitCost": 5},
        ])
        frame = process_sales_data(records)
        range_end = datetime(2025, 1, 11)
        for metric, leader in (("profit", "profit leader"), ("margin", "margin leader")):
            with self.subTest(metric=metric):
                result = analyze_top_rolls(frame, "week", 1, sort_by=metric, range_end=range_end)
                self.assertEqual([item["name"] for item in result], [leader])
        self.assertEqual(len(analyze_top_rolls(frame, "week", 12, range_end=range_end)), 12)


if __name__ == "__main__":
    unittest.main()
